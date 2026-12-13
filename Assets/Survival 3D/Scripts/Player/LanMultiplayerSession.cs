using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Collections.Concurrent;
using UnityEngine;
using UnityEngine.UI;

/// <summary>
/// Small host-and-join LAN transport for showing astronaut players in the existing game.
/// This deliberately synchronizes player pose and suit only; it does not pretend to sync
/// inventory, harvesting, enemies, or world edits.
/// </summary>
public sealed class LanMultiplayerSession : MonoBehaviour
{
    public const int Port = 27931;
    private const int MaximumClients = 8;
    private const float ClientSendInterval = 0.05f;
    private const float HostSnapshotInterval = 0.10f;
    private const string ModeKey = "survival.lan.mode";
    private const string HostKey = "survival.lan.host";
    private const string NameKey = "survival.lan.player-name";

    private enum InboundKind
    {
        PeerLine,
        PeerClosed,
        PeerConnected,
        ClientConnected,
        ClientLine,
        ClientFailed,
        ClientClosed
    }

    [Serializable]
    private sealed class Packet
    {
        public string type;
        public string id;
        public string displayName;
        public int skin;
        public float x;
        public float y;
        public float z;
        public float yaw;
        public float pitch;
        public float speed;
    }

    private sealed class Peer
    {
        public readonly TcpClient Client;
        public readonly StreamReader Reader;
        public readonly StreamWriter Writer;
        public readonly SemaphoreSlim SendGate = new SemaphoreSlim(1, 1);
        public readonly string Id;
        public int Seat;
        public bool Joined;
        public bool HasState;
        public bool Closed;
        public string DisplayName = "Космонавт";
        public int Skin;
        public Vector3 Position;
        public float Yaw;
        public float Pitch;
        public float Speed;

        public Peer(TcpClient client, string id)
        {
            Client = client;
            Id = id;
            NetworkStream stream = client.GetStream();
            Reader = new StreamReader(stream, new UTF8Encoding(false));
            Writer = new StreamWriter(stream, new UTF8Encoding(false)) { AutoFlush = true };
        }
    }

    private sealed class Inbound
    {
        public InboundKind Kind;
        public Peer Peer;
        public string Line;
        public string Error;
    }

    private readonly ConcurrentQueue<Inbound> inbound = new ConcurrentQueue<Inbound>();
    private readonly List<Peer> peers = new List<Peer>();
    private readonly object peerLock = new object();
    private readonly Dictionary<string, AstronautAppearance> remotePlayers = new Dictionary<string, AstronautAppearance>();
    private readonly SemaphoreSlim clientSendGate = new SemaphoreSlim(1, 1);

    private PlayerController localPlayer;
    private AstronautAppearance localAppearance;
    private TcpListener listener;
    private TcpClient client;
    private StreamReader clientReader;
    private StreamWriter clientWriter;
    private CancellationTokenSource lifetime;
    private Text statusLabel;
    private string mode = "solo";
    private string localId = string.Empty;
    private string localName = "Космонавт";
    private string requestedHost = string.Empty;
    private string hostIpv4Addresses = "не удалось определить";
    private float nextSendTime;
    private float nextSnapshotTime;
    private float nextStatusTime;
    private bool clientConnected;
    private bool shuttingDown;

    public static void PrepareSolo()
    {
        PlayerPrefs.SetString(ModeKey, "solo");
        PlayerPrefs.DeleteKey(HostKey);
        PlayerPrefs.Save();
    }

    public static void PrepareHost(string displayName)
    {
        PlayerPrefs.SetString(ModeKey, "host");
        PlayerPrefs.SetString(NameKey, SanitizeName(displayName));
        PlayerPrefs.DeleteKey(HostKey);
        PlayerPrefs.Save();
    }

    public static void PrepareClient(string hostAddress, string displayName)
    {
        PlayerPrefs.SetString(ModeKey, "client");
        PlayerPrefs.SetString(NameKey, SanitizeName(displayName));
        PlayerPrefs.SetString(HostKey, (hostAddress ?? string.Empty).Trim());
        PlayerPrefs.Save();
    }

    private void Awake()
    {
        localPlayer = GetComponent<PlayerController>();
        localAppearance = GetComponent<AstronautAppearance>();
        lifetime = new CancellationTokenSource();
    }

    private void Start()
    {
        mode = PlayerPrefs.GetString(ModeKey, "solo");
        requestedHost = PlayerPrefs.GetString(HostKey, string.Empty).Trim();
        localName = SanitizeName(PlayerPrefs.GetString(NameKey, "Космонавт"));
        // Consume the menu's one-shot launch choice so a later direct/editor launch cannot
        // accidentally reopen an old host or client session.
        PlayerPrefs.SetString(ModeKey, "solo");
        PlayerPrefs.DeleteKey(HostKey);
        PlayerPrefs.Save();

        if (localAppearance == null)
            localAppearance = GetComponent<AstronautAppearance>();

        if (mode == "host")
        {
            BeginHost();
        }
        else if (mode == "client")
        {
            BeginClient(requestedHost);
        }
        else
        {
            mode = "solo";
            enabled = false;
        }
    }

    private void Update()
    {
        ProcessInboundMessages();
        float now = Time.unscaledTime;

        if (mode == "host" && listener != null && now >= nextSnapshotTime)
        {
            nextSnapshotTime = now + HostSnapshotInterval;
            BroadcastHostSnapshot();
        }
        else if (mode == "client" && clientConnected && !string.IsNullOrEmpty(localId) && now >= nextSendTime)
        {
            nextSendTime = now + ClientSendInterval;
            SendClientPacket(CaptureLocalState("state", localId));
        }

        if (now >= nextStatusTime)
        {
            nextStatusTime = now + 0.25f;
            RefreshStatusLabel();
        }
    }

    private void BeginHost()
    {
        try
        {
            hostIpv4Addresses = GetLocalIpv4Addresses();
            listener = new TcpListener(IPAddress.Any, Port);
            listener.Start(MaximumClients);
            localId = "host";
            CreateStatusHud();
            SetStatus("LAN-хост запущен · порт " + Port + "\nАдрес: " + hostIpv4Addresses + "\nПодключено: 1 / " + (MaximumClients + 1));
            Task acceptTask = AcceptPeersAsync();
        }
        catch (Exception exception)
        {
            Debug.LogError("Could not start the LAN host: " + exception);
            CreateStatusHud();
            SetStatus("Не удалось запустить LAN-хост. Проверьте порт " + Port + ".", true);
            CloseListener();
        }
    }

    private void BeginClient(string hostAddress)
    {
        CreateStatusHud();
        if (string.IsNullOrEmpty(hostAddress))
        {
            SetStatus("Не указан адрес хоста. Вернитесь в меню и введите IP.", true);
            return;
        }

        SetStatus("Подключение к " + hostAddress + ":" + Port + "…");
        Task connectTask = ConnectToHostAsync(hostAddress);
    }

    private async Task AcceptPeersAsync()
    {
        CancellationToken token = lifetime != null ? lifetime.Token : CancellationToken.None;
        while (!token.IsCancellationRequested && !shuttingDown)
        {
            TcpClient accepted = null;
            try
            {
                accepted = await listener.AcceptTcpClientAsync().ConfigureAwait(false);
                accepted.NoDelay = true;

                Peer peer = new Peer(accepted, Guid.NewGuid().ToString("N"));
                bool full;
                lock (peerLock)
                {
                    full = peers.Count >= MaximumClients;
                    if (!full)
                    {
                        // Reuse a freed spawn slot without overlapping a player who is still connected.
                        for (int seat = 1; seat <= MaximumClients && peer.Seat == 0; seat++)
                        {
                            bool occupied = false;
                            for (int i = 0; i < peers.Count; i++)
                            {
                                if (peers[i].Seat == seat)
                                {
                                    occupied = true;
                                    break;
                                }
                            }
                            if (!occupied)
                                peer.Seat = seat;
                        }
                        full = peer.Seat == 0;
                        if (!full)
                            peers.Add(peer);
                    }
                }

                if (full)
                {
                    await peer.Writer.WriteLineAsync("{\"type\":\"full\"}").ConfigureAwait(false);
                    accepted.Close();
                    continue;
                }

                inbound.Enqueue(new Inbound { Kind = InboundKind.PeerConnected, Peer = peer });
                Task readTask = ReadPeerAsync(peer);
            }
            catch (ObjectDisposedException)
            {
                break;
            }
            catch (SocketException)
            {
                if (!shuttingDown && listener != null)
                    inbound.Enqueue(new Inbound { Kind = InboundKind.ClientFailed, Error = "Сокет LAN-хоста был остановлен." });
                break;
            }
            catch (Exception exception)
            {
                if (accepted != null)
                    accepted.Close();
                if (!shuttingDown)
                    inbound.Enqueue(new Inbound { Kind = InboundKind.ClientFailed, Error = "Ошибка приёма LAN-подключения: " + exception.Message });
            }
        }
    }

    private async Task ReadPeerAsync(Peer peer)
    {
        try
        {
            while (!shuttingDown && peer.Client.Connected)
            {
                string line = await peer.Reader.ReadLineAsync().ConfigureAwait(false);
                if (line == null)
                    break;
                if (line.Length > 2048)
                    throw new InvalidDataException("LAN message was too large.");
                inbound.Enqueue(new Inbound { Kind = InboundKind.PeerLine, Peer = peer, Line = line });
            }
        }
        catch (Exception)
        {
            // The main thread removes the peer from the concurrent session list below.
        }
        finally
        {
            inbound.Enqueue(new Inbound { Kind = InboundKind.PeerClosed, Peer = peer });
        }
    }

    private async Task ConnectToHostAsync(string hostAddress)
    {
        TcpClient candidate = new TcpClient();
        try
        {
            Task connection = candidate.ConnectAsync(hostAddress, Port);
            Task timeout = Task.Delay(8000);
            Task completed = await Task.WhenAny(connection, timeout).ConfigureAwait(false);
            if (completed != connection)
            {
                candidate.Close();
                throw new TimeoutException("Хост не ответил за 8 секунд.");
            }
            await connection.ConfigureAwait(false);
            candidate.NoDelay = true;

            NetworkStream stream = candidate.GetStream();
            StreamReader reader = new StreamReader(stream, new UTF8Encoding(false));
            StreamWriter writer = new StreamWriter(stream, new UTF8Encoding(false)) { AutoFlush = true };
            if (shuttingDown)
            {
                candidate.Close();
                return;
            }

            client = candidate;
            clientReader = reader;
            clientWriter = writer;
            inbound.Enqueue(new Inbound { Kind = InboundKind.ClientConnected });

            while (!shuttingDown && candidate.Connected)
            {
                string line = await reader.ReadLineAsync().ConfigureAwait(false);
                if (line == null)
                    break;
                if (line.Length > 2048)
                    throw new InvalidDataException("LAN message was too large.");
                inbound.Enqueue(new Inbound { Kind = InboundKind.ClientLine, Line = line });
            }
        }
        catch (Exception exception)
        {
            if (!shuttingDown)
                inbound.Enqueue(new Inbound { Kind = InboundKind.ClientFailed, Error = exception.Message });
        }
        finally
        {
            if (candidate != null)
                candidate.Close();
            if (!shuttingDown)
                inbound.Enqueue(new Inbound { Kind = InboundKind.ClientClosed });
        }
    }

    private void ProcessInboundMessages()
    {
        Inbound message;
        while (inbound.TryDequeue(out message))
        {
            if (message == null)
                continue;

            switch (message.Kind)
            {
                case InboundKind.PeerLine:
                    HandlePeerPacket(message.Peer, message.Line);
                    break;
                case InboundKind.PeerClosed:
                    RemovePeer(message.Peer);
                    break;
                case InboundKind.PeerConnected:
                    if (message.Peer != null && !message.Peer.Closed)
                    {
                        double angle = (message.Peer.Seat - 1) * 2.399963229728653;
                        Vector3 hostPosition = localPlayer != null ? localPlayer.transform.position : transform.position;
                        float hostYaw = localPlayer != null ? localPlayer.transform.eulerAngles.y : transform.eulerAngles.y;
                        Vector3 spawn = hostPosition + new Vector3((float)Math.Cos(angle) * 2.5f, 0f,
                            (float)Math.Sin(angle) * 2.5f);
                        SendPeerPacket(message.Peer, new Packet
                        {
                            type = "welcome",
                            id = message.Peer.Id,
                            x = spawn.x,
                            y = spawn.y,
                            z = spawn.z,
                            yaw = hostYaw
                        });
                    }
                    break;
                case InboundKind.ClientConnected:
                    clientConnected = true;
                    SetStatus("Соединение установлено · ожидаем подтверждение хоста…");
                    break;
                case InboundKind.ClientLine:
                    HandleServerPacket(message.Line);
                    break;
                case InboundKind.ClientFailed:
                    SetStatus("Сетевая ошибка: " + message.Error, true);
                    Debug.LogWarning("LAN session error: " + message.Error);
                    if (mode == "client")
                    {
                        CloseClientConnection();
                        ClearRemotePlayers();
                    }
                    break;
                case InboundKind.ClientClosed:
                    if (clientConnected && !shuttingDown)
                        SetStatus("Соединение с хостом потеряно.", true);
                    clientConnected = false;
                    ClearRemotePlayers();
                    break;
            }
        }
    }

    private void HandlePeerPacket(Peer peer, string line)
    {
        if (peer == null || peer.Closed || string.IsNullOrEmpty(line))
            return;

        Packet packet;
        try
        {
            packet = JsonUtility.FromJson<Packet>(line);
        }
        catch (Exception exception)
        {
            Debug.LogWarning("Ignored malformed LAN message: " + exception.Message);
            return;
        }
        if (packet == null)
            return;

        if (packet.type == "hello")
        {
            if (peer.Joined)
                return;
            peer.Joined = true;
            peer.DisplayName = SanitizeName(packet.displayName);
            peer.Skin = Mathf.Clamp(packet.skin, 0, AstronautSkinCatalog.SkinCount - 1);
            SetStatus("LAN-хост · игроков: " + (ConnectedPeerCount() + 1) + " / " + (MaximumClients + 1) + "\nАдрес: " + hostIpv4Addresses);
            return;
        }

        if (packet.type != "state" || !peer.Joined || !IsValidPose(packet))
            return;

        peer.Position = new Vector3(packet.x, packet.y, packet.z);
        peer.Yaw = Mathf.Repeat(packet.yaw, 360f);
        peer.Pitch = Mathf.Clamp(packet.pitch, -80f, 80f);
        peer.Speed = Mathf.Clamp01(packet.speed);
        peer.Skin = Mathf.Clamp(packet.skin, 0, AstronautSkinCatalog.SkinCount - 1);
        if (!string.IsNullOrEmpty(packet.displayName))
            peer.DisplayName = SanitizeName(packet.displayName);
        peer.HasState = true;
        UpsertRemotePlayer(peer.Id, peer.DisplayName, peer.Skin, peer.Position, peer.Yaw, peer.Pitch, peer.Speed);
    }

    private void HandleServerPacket(string line)
    {
        if (string.IsNullOrEmpty(line))
            return;

        Packet packet;
        try
        {
            packet = JsonUtility.FromJson<Packet>(line);
        }
        catch (Exception exception)
        {
            Debug.LogWarning("Ignored malformed host message: " + exception.Message);
            return;
        }
        if (packet == null)
            return;

        if (packet.type == "welcome")
        {
            if (string.IsNullOrEmpty(packet.id) || !IsValidPose(packet))
            {
                SetStatus("Хост прислал некорректный идентификатор или точку появления.", true);
                return;
            }
            localId = packet.id;
            if (localPlayer != null)
                localPlayer.SetNetworkSpawn(new Vector3(packet.x, packet.y, packet.z), packet.yaw);
            SendClientPacket(new Packet
            {
                type = "hello",
                displayName = localName,
                skin = localAppearance != null ? localAppearance.SkinIndex : AstronautSkinCatalog.SelectedIndex
            });
            SetStatus("Подключено к " + requestedHost + " · передаём костюм и позицию…");
            return;
        }

        if (packet.type == "full")
        {
            SetStatus("Комната заполнена. Максимум: " + (MaximumClients + 1) + " игроков.", true);
            CloseClientConnection();
            return;
        }

        if (packet.type == "left")
        {
            RemoveRemotePlayer(packet.id);
            return;
        }

        if (packet.type != "state" || string.IsNullOrEmpty(packet.id) || packet.id == localId || !IsValidPose(packet))
            return;

        UpsertRemotePlayer(packet.id, SanitizeName(packet.displayName), packet.skin,
            new Vector3(packet.x, packet.y, packet.z), packet.yaw, packet.pitch, packet.speed);
    }

    private void BroadcastHostSnapshot()
    {
        List<Peer> snapshot = GetPeersSnapshot();
        if (snapshot.Count == 0)
            return;

        Packet hostState = CaptureLocalState("state", "host");
        for (int i = 0; i < snapshot.Count; i++)
        {
            Peer recipient = snapshot[i];
            if (recipient == null || recipient.Closed || !recipient.Joined)
                continue;

            SendPeerPacket(recipient, hostState);
            for (int j = 0; j < snapshot.Count; j++)
            {
                Peer other = snapshot[j];
                if (other == null || other == recipient || other.Closed || !other.Joined || !other.HasState)
                    continue;
                SendPeerPacket(recipient, CreateStatePacket(other));
            }
        }
    }

    private Packet CaptureLocalState(string packetType, string id)
    {
        Vector3 position = localPlayer != null ? localPlayer.transform.position : transform.position;
        float yaw = localPlayer != null ? localPlayer.transform.eulerAngles.y : transform.eulerAngles.y;
        float pitch = 0f;
        if (localPlayer != null && localPlayer.cameraContainer != null)
        {
            pitch = localPlayer.cameraContainer.localEulerAngles.x;
            if (pitch > 180f)
                pitch -= 360f;
        }

        Vector3 velocity = localPlayer != null ? localPlayer.Velocity : Vector3.zero;
        float horizontalSpeed = new Vector2(velocity.x, velocity.z).magnitude;
        return new Packet
        {
            type = packetType,
            id = id,
            displayName = localName,
            skin = localAppearance != null ? localAppearance.SkinIndex : AstronautSkinCatalog.SelectedIndex,
            x = position.x,
            y = position.y,
            z = position.z,
            yaw = yaw,
            pitch = pitch,
            speed = Mathf.Clamp01(horizontalSpeed / 4.8f)
        };
    }

    private Packet CreateStatePacket(Peer peer)
    {
        return new Packet
        {
            type = "state",
            id = peer.Id,
            displayName = peer.DisplayName,
            skin = peer.Skin,
            x = peer.Position.x,
            y = peer.Position.y,
            z = peer.Position.z,
            yaw = peer.Yaw,
            pitch = peer.Pitch,
            speed = peer.Speed
        };
    }

    private void UpsertRemotePlayer(string id, string displayName, int skin, Vector3 position,
        float yaw, float pitch, float speed)
    {
        if (string.IsNullOrEmpty(id) || id == localId)
            return;

        AstronautAppearance avatar;
        if (!remotePlayers.TryGetValue(id, out avatar) || avatar == null)
        {
            GameObject remoteObject = new GameObject("LAN Astronaut " + id.Substring(0, Mathf.Min(id.Length, 8)));
            remoteObject.transform.position = position;
            avatar = remoteObject.AddComponent<AstronautAppearance>();
            avatar.ConfigureRemote(id, SanitizeName(displayName), skin, position, yaw);
            remotePlayers[id] = avatar;
        }
        else
        {
            avatar.SetRemoteSkin(skin);
        }
        avatar.SetRemotePose(position, yaw, pitch, speed);
    }

    private void ClearRemotePlayers()
    {
        foreach (KeyValuePair<string, AstronautAppearance> entry in remotePlayers)
        {
            if (entry.Value != null)
                Destroy(entry.Value.gameObject);
        }
        remotePlayers.Clear();
    }

    private void RemoveRemotePlayer(string id)
    {
        if (string.IsNullOrEmpty(id))
            return;
        AstronautAppearance avatar;
        if (remotePlayers.TryGetValue(id, out avatar))
        {
            remotePlayers.Remove(id);
            if (avatar != null)
                Destroy(avatar.gameObject);
        }
    }

    private void RemovePeer(Peer peer)
    {
        if (peer == null || peer.Closed)
            return;

        peer.Closed = true;
        lock (peerLock)
            peers.Remove(peer);

        if (peer.Joined)
        {
            RemoveRemotePlayer(peer.Id);
            BroadcastLeft(peer.Id);
            SetStatus("LAN-хост · игроков: " + (ConnectedPeerCount() + 1) + " / " + (MaximumClients + 1) + "\nАдрес: " + hostIpv4Addresses);
        }
        ClosePeer(peer);
    }

    private void BroadcastLeft(string id)
    {
        Packet packet = new Packet { type = "left", id = id };
        List<Peer> snapshot = GetPeersSnapshot();
        for (int i = 0; i < snapshot.Count; i++)
        {
            if (snapshot[i].Joined && !snapshot[i].Closed)
                SendPeerPacket(snapshot[i], packet);
        }
    }

    private int ConnectedPeerCount()
    {
        int count = 0;
        List<Peer> snapshot = GetPeersSnapshot();
        for (int i = 0; i < snapshot.Count; i++)
            if (snapshot[i].Joined && !snapshot[i].Closed)
                count++;
        return count;
    }

    private List<Peer> GetPeersSnapshot()
    {
        lock (peerLock)
            return new List<Peer>(peers);
    }

    private void SendPeerPacket(Peer peer, Packet packet)
    {
        if (peer == null || peer.Closed || peer.Writer == null || !peer.SendGate.Wait(0))
            return;
        string json = JsonUtility.ToJson(packet);
        Task writeTask = WritePeerPacketAsync(peer, json);
    }

    private async Task WritePeerPacketAsync(Peer peer, string json)
    {
        try
        {
            await peer.Writer.WriteLineAsync(json).ConfigureAwait(false);
            await peer.Writer.FlushAsync().ConfigureAwait(false);
        }
        catch (Exception)
        {
            inbound.Enqueue(new Inbound { Kind = InboundKind.PeerClosed, Peer = peer });
        }
        finally
        {
            peer.SendGate.Release();
        }
    }

    private void SendClientPacket(Packet packet)
    {
        if (!clientConnected || clientWriter == null)
            return;
        string json = JsonUtility.ToJson(packet);
        Task writeTask = WriteClientPacketAsync(json);
    }

    private async Task WriteClientPacketAsync(string json)
    {
        if (!await clientSendGate.WaitAsync(0).ConfigureAwait(false))
            return;
        try
        {
            if (clientWriter != null)
            {
                await clientWriter.WriteLineAsync(json).ConfigureAwait(false);
                await clientWriter.FlushAsync().ConfigureAwait(false);
            }
        }
        catch (Exception exception)
        {
            if (!shuttingDown)
                inbound.Enqueue(new Inbound { Kind = InboundKind.ClientFailed, Error = exception.Message });
        }
        finally
        {
            clientSendGate.Release();
        }
    }

    private static bool IsValidPose(Packet packet)
    {
        return IsFinite(packet.x) && IsFinite(packet.y) && IsFinite(packet.z) &&
               IsFinite(packet.yaw) && IsFinite(packet.pitch) && IsFinite(packet.speed) &&
               Mathf.Abs(packet.x) < 10000f && Mathf.Abs(packet.y) < 10000f && Mathf.Abs(packet.z) < 10000f;
    }

    private static bool IsFinite(float value)
    {
        return !float.IsNaN(value) && !float.IsInfinity(value);
    }

    private static string SanitizeName(string value)
    {
        if (string.IsNullOrEmpty(value))
            return "Космонавт";

        StringBuilder safe = new StringBuilder(24);
        for (int i = 0; i < value.Length && safe.Length < 20; i++)
        {
            char c = value[i];
            if (!char.IsControl(c) && c != '\\' && c != '\n' && c != '\r')
                safe.Append(c);
        }
        string result = safe.ToString().Trim();
        return result.Length == 0 ? "Космонавт" : result;
    }

    private void CreateStatusHud()
    {
        if (statusLabel != null)
            return;

        GameObject canvasObject = new GameObject("LAN Status HUD", typeof(RectTransform), typeof(Canvas), typeof(CanvasScaler));
        Canvas hudCanvas = canvasObject.GetComponent<Canvas>();
        hudCanvas.renderMode = RenderMode.ScreenSpaceOverlay;
        hudCanvas.sortingOrder = 50;
        CanvasScaler scaler = canvasObject.GetComponent<CanvasScaler>();
        scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        scaler.referenceResolution = new Vector2(1920f, 1080f);
        scaler.matchWidthOrHeight = 1f;

        GameObject panel = new GameObject("Status panel", typeof(RectTransform), typeof(Image));
        panel.transform.SetParent(canvasObject.transform, false);
        RectTransform panelRect = panel.GetComponent<RectTransform>();
        panelRect.anchorMin = panelRect.anchorMax = new Vector2(1f, 1f);
        panelRect.pivot = new Vector2(1f, 1f);
        panelRect.anchoredPosition = new Vector2(-20f, -18f);
        panelRect.sizeDelta = new Vector2(600f, 94f);
        Image background = panel.GetComponent<Image>();
        background.sprite = Sprite.Create(Texture2D.whiteTexture, new Rect(0f, 0f, 1f, 1f), new Vector2(0.5f, 0.5f));
        background.color = new Color(0.015f, 0.035f, 0.05f, 0.78f);
        background.raycastTarget = false;

        GameObject textObject = new GameObject("Connection and players", typeof(RectTransform), typeof(Text));
        textObject.transform.SetParent(panel.transform, false);
        RectTransform textRect = textObject.GetComponent<RectTransform>();
        textRect.anchorMin = Vector2.zero;
        textRect.anchorMax = Vector2.one;
        textRect.pivot = new Vector2(0.5f, 0.5f);
        textRect.offsetMin = new Vector2(14f, 8f);
        textRect.offsetMax = new Vector2(-14f, -8f);
        statusLabel = textObject.GetComponent<Text>();
        statusLabel.font = Resources.GetBuiltinResource<Font>("Arial.ttf");
        if (statusLabel.font == null)
            statusLabel.font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
        statusLabel.fontSize = 14;
        statusLabel.fontStyle = FontStyle.Bold;
        statusLabel.alignment = TextAnchor.MiddleLeft;
        statusLabel.color = new Color(0.86f, 0.96f, 0.98f, 1f);
        statusLabel.horizontalOverflow = HorizontalWrapMode.Wrap;
        statusLabel.verticalOverflow = VerticalWrapMode.Truncate;
        statusLabel.raycastTarget = false;
    }

    private void SetStatus(string value, bool error = false)
    {
        if (statusLabel == null)
            return;
        statusLabel.text = value ?? string.Empty;
        statusLabel.color = error ? new Color(1f, 0.57f, 0.48f, 1f) : new Color(0.86f, 0.96f, 0.98f, 1f);
    }

    private void RefreshStatusLabel()
    {
        if (statusLabel == null)
            return;
        if (mode == "host" && listener != null)
        {
            SetStatus("LAN-ХОСТ · " + (ConnectedPeerCount() + 1) + " / " + (MaximumClients + 1) + " игроков\n" +
                "Порт " + Port + " · IP: " + hostIpv4Addresses);
        }
        else if (mode == "client" && clientConnected && !string.IsNullOrEmpty(localId))
        {
            SetStatus("LAN · подключено к " + requestedHost + "\n" + remotePlayers.Count + " других космонавтов в мире");
        }
    }

    private static string GetLocalIpv4Addresses()
    {
        List<string> ipv4 = new List<string>();
        HashSet<string> unique = new HashSet<string>(StringComparer.Ordinal);

        try
        {
            NetworkInterface[] interfaces = NetworkInterface.GetAllNetworkInterfaces();
            for (int i = 0; i < interfaces.Length; i++)
            {
                if (interfaces[i].OperationalStatus != OperationalStatus.Up ||
                    interfaces[i].NetworkInterfaceType == NetworkInterfaceType.Loopback)
                    continue;

                UnicastIPAddressInformationCollection unicastAddresses = interfaces[i].GetIPProperties().UnicastAddresses;
                for (int j = 0; j < unicastAddresses.Count; j++)
                {
                    IPAddress address = unicastAddresses[j].Address;
                    if (address.AddressFamily != AddressFamily.InterNetwork || IPAddress.IsLoopback(address))
                        continue;
                    string value = address.ToString();
                    if (unique.Add(value))
                        ipv4.Add(value);
                }
            }
        }
        catch
        {
            // Some Unity platform backends do not expose NetworkInterface enumeration.
        }

        // DNS is a useful fallback on platforms where network-interface enumeration is unavailable.
        try
        {
            IPAddress[] addresses = Dns.GetHostAddresses(Dns.GetHostName());
            for (int i = 0; i < addresses.Length; i++)
            {
                IPAddress address = addresses[i];
                if (address.AddressFamily != AddressFamily.InterNetwork || IPAddress.IsLoopback(address))
                    continue;
                string value = address.ToString();
                if (unique.Add(value))
                    ipv4.Add(value);
            }
        }
        catch
        {
            // Keep any addresses gathered from active interfaces.
        }

        return ipv4.Count == 0 ? "не удалось определить" : string.Join(", ", ipv4.ToArray());
    }

    private void ClosePeer(Peer peer)
    {
        if (peer == null)
            return;
        try { peer.Client.Close(); } catch { }
        try { peer.Reader.Dispose(); } catch { }
        try { peer.Writer.Dispose(); } catch { }
    }

    private void CloseListener()
    {
        if (listener == null)
            return;
        try { listener.Stop(); } catch { }
        listener = null;
    }

    private void CloseClientConnection()
    {
        clientConnected = false;
        try { if (client != null) client.Close(); } catch { }
        client = null;
        clientReader = null;
        clientWriter = null;
    }

    private void OnApplicationQuit()
    {
        Shutdown();
    }

    private void OnDestroy()
    {
        Shutdown();
        foreach (KeyValuePair<string, AstronautAppearance> entry in remotePlayers)
        {
            if (entry.Value != null)
                Destroy(entry.Value.gameObject);
        }
        remotePlayers.Clear();
    }

    private void Shutdown()
    {
        if (shuttingDown)
            return;
        shuttingDown = true;

        if (lifetime != null)
        {
            lifetime.Cancel();
            lifetime.Dispose();
            lifetime = null;
        }
        CloseListener();
        CloseClientConnection();

        List<Peer> snapshot = GetPeersSnapshot();
        lock (peerLock)
            peers.Clear();
        for (int i = 0; i < snapshot.Count; i++)
        {
            snapshot[i].Closed = true;
            ClosePeer(snapshot[i]);
        }
    }
}
