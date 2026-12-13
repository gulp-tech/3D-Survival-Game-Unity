using System.Collections.Generic;
using UnityEngine;
using UnityEngine.UI;

/// <summary>
/// Builds a lightweight, textured expedition-suit avatar from collider-free primitives.
/// The local full body is hidden in first person while the gloves stay attached to the
/// camera; remote LAN players use the complete suit and a floating callsign.
/// </summary>
public sealed class AstronautAppearance : MonoBehaviour
{
    private enum MaterialRole
    {
        Suit,
        Accent,
        Secondary,
        Dark,
        Visor,
        Glow,
        Metal,
        Glove
    }

    private static readonly Dictionary<int, Material[]> MaterialCache = new Dictionary<int, Material[]>();
    private static Sprite whiteSprite;
    private static readonly MaterialRole[] MaterialRoles =
    {
        MaterialRole.Suit, MaterialRole.Accent, MaterialRole.Secondary, MaterialRole.Dark,
        MaterialRole.Visor, MaterialRole.Glow, MaterialRole.Metal, MaterialRole.Glove
    };

    private readonly Dictionary<Renderer, MaterialRole> partRoles = new Dictionary<Renderer, MaterialRole>();
    private Transform bodyRoot;
    private Transform helmetPivot;
    private Transform firstPersonRoot;
    private Transform leftArmPivot;
    private Transform rightArmPivot;
    private Transform leftLegPivot;
    private Transform rightLegPivot;
    private Transform nameplate;
    private TextMesh nameText;
    private Transform cameraMount;
    private PlayerController localController;
    private GameObject reticleCanvas;

    private Vector3 targetPosition;
    private Quaternion targetRotation;
    private float targetPitch;
    private bool hasRemotePose;
    private float movementBlend;
    private int skinIndex;

    public bool IsLocalPlayer { get; private set; }
    public bool IsRemotePlayer { get; private set; }
    public int SkinIndex { get { return skinIndex; } }
    public string NetworkId { get; private set; }

    public void ConfigureLocal(Transform firstPersonCamera)
    {
        IsLocalPlayer = true;
        IsRemotePlayer = false;
        NetworkId = string.Empty;
        cameraMount = firstPersonCamera;
        localController = GetComponent<PlayerController>();
        if (cameraMount == null && Camera.main != null)
            cameraMount = Camera.main.transform;

        skinIndex = AstronautSkinCatalog.SelectedIndex;
        BuildAvatar();
        bodyRoot.gameObject.SetActive(false);
        BuildFirstPersonArms();
        BuildReticle();
    }

    public void ConfigurePreview(int newSkinIndex)
    {
        IsLocalPlayer = false;
        IsRemotePlayer = false;
        NetworkId = string.Empty;
        skinIndex = Mathf.Clamp(newSkinIndex, 0, AstronautSkinCatalog.SkinCount - 1);
        BuildAvatar();
    }

    public void ConfigureRemote(string networkId, string playerName, int newSkinIndex,
        Vector3 initialPosition, float initialYaw)
    {
        IsLocalPlayer = false;
        IsRemotePlayer = true;
        NetworkId = networkId ?? string.Empty;
        skinIndex = Mathf.Clamp(newSkinIndex, 0, AstronautSkinCatalog.SkinCount - 1);
        targetPosition = initialPosition;
        targetRotation = Quaternion.Euler(0f, initialYaw, 0f);
        transform.position = initialPosition;
        transform.rotation = targetRotation;
        hasRemotePose = true;

        BuildAvatar();
        CreateNameplate(string.IsNullOrEmpty(playerName) ? "КОСМОНАВТ" : playerName);
    }

    public void SetSkin(int newSkinIndex)
    {
        newSkinIndex = Mathf.Clamp(newSkinIndex, 0, AstronautSkinCatalog.SkinCount - 1);
        if (skinIndex == newSkinIndex)
            return;

        skinIndex = newSkinIndex;
        ApplyMaterials();
    }

    public void SetRemotePose(Vector3 position, float yaw, float pitch, float normalizedSpeed)
    {
        if (!IsRemotePlayer)
            return;

        targetPosition = position;
        targetRotation = Quaternion.Euler(0f, yaw, 0f);
        targetPitch = Mathf.Clamp(pitch, -80f, 80f);
        movementBlend = Mathf.Clamp01(normalizedSpeed);
        hasRemotePose = true;
    }

    public void SetRemoteSkin(int newSkinIndex)
    {
        SetSkin(newSkinIndex);
    }

    private void LateUpdate()
    {
        if (IsLocalPlayer)
        {
            if (reticleCanvas != null && localController != null)
                reticleCanvas.SetActive(localController.canLook);
            return;
        }
        if (!IsRemotePlayer || !hasRemotePose)
            return;

        float delta = Mathf.Max(Time.unscaledDeltaTime, 0.0001f);
        float blend = 1f - Mathf.Exp(-14f * delta);
        transform.position = Vector3.Lerp(transform.position, targetPosition, blend);
        transform.rotation = Quaternion.Slerp(transform.rotation, targetRotation, blend);

        if (helmetPivot != null)
            helmetPivot.localRotation = Quaternion.Slerp(helmetPivot.localRotation,
                Quaternion.Euler(targetPitch, 0f, 0f), blend);

        AnimateRemoteAvatar();
        FaceNameplateToCamera();
    }

    private void BuildAvatar()
    {
        if (bodyRoot != null)
            Destroy(bodyRoot.gameObject);
        partRoles.Clear();

        bodyRoot = new GameObject("Astronaut suit mesh").transform;
        bodyRoot.SetParent(transform, false);
        bodyRoot.gameObject.layer = gameObject.layer;
        bodyRoot.localPosition = Vector3.zero;
        bodyRoot.localRotation = Quaternion.identity;

        // Main suit shell, reinforced waist and a compact life-support backpack.
        MakePart("Pressure suit torso", PrimitiveType.Capsule, bodyRoot,
            new Vector3(0f, 1.03f, 0f), new Vector3(0.56f, 0.66f, 0.38f), Quaternion.identity, MaterialRole.Suit);
        MakePart("Waist seal", PrimitiveType.Cylinder, bodyRoot,
            new Vector3(0f, 0.77f, 0f), new Vector3(0.46f, 0.09f, 0.34f), Quaternion.identity, MaterialRole.Dark);
        MakePart("Life support pack", PrimitiveType.Cube, bodyRoot,
            new Vector3(0f, 1.05f, -0.27f), new Vector3(0.43f, 0.63f, 0.22f), Quaternion.identity, MaterialRole.Dark);
        MakePart("Backpack top shell", PrimitiveType.Cube, bodyRoot,
            new Vector3(0f, 1.32f, -0.39f), new Vector3(0.33f, 0.11f, 0.035f), Quaternion.identity, MaterialRole.Secondary);
        MakePart("Backpack status light", PrimitiveType.Cube, bodyRoot,
            new Vector3(0f, 1.05f, -0.39f), new Vector3(0.18f, 0.08f, 0.03f), Quaternion.identity, MaterialRole.Glow);

        for (int side = -1; side <= 1; side += 2)
        {
            float x = side * 0.245f;
            MakePart("Oxygen canister", PrimitiveType.Cylinder, bodyRoot,
                new Vector3(x, 1.06f, -0.29f), new Vector3(0.105f, 0.25f, 0.105f), Quaternion.identity, MaterialRole.Secondary);
            MakePart("Oxygen canister cap", PrimitiveType.Cylinder, bodyRoot,
                new Vector3(x, 1.32f, -0.29f), new Vector3(0.112f, 0.035f, 0.112f), Quaternion.identity, MaterialRole.Metal);
            MakePart("Shoulder shell", PrimitiveType.Sphere, bodyRoot,
                new Vector3(side * 0.27f, 1.31f, 0.015f), new Vector3(0.23f, 0.21f, 0.23f), Quaternion.identity, MaterialRole.Secondary);
            MakePart("Shoulder ID stripe", PrimitiveType.Cube, bodyRoot,
                new Vector3(side * 0.315f, 1.34f, 0.15f), new Vector3(0.075f, 0.13f, 0.025f),
                Quaternion.Euler(0f, 0f, side * -12f), MaterialRole.Accent);
        }

        // Chest control unit and readable suit markings.
        MakePart("Chest plate gasket", PrimitiveType.Cube, bodyRoot,
            new Vector3(0f, 1.12f, 0.197f), new Vector3(0.32f, 0.30f, 0.075f), Quaternion.identity, MaterialRole.Accent);
        MakePart("Chest control screen", PrimitiveType.Cube, bodyRoot,
            new Vector3(0f, 1.125f, 0.241f), new Vector3(0.255f, 0.225f, 0.018f), Quaternion.identity, MaterialRole.Dark);
        MakePart("Chest display glass", PrimitiveType.Cube, bodyRoot,
            new Vector3(0f, 1.155f, 0.253f), new Vector3(0.17f, 0.08f, 0.009f), Quaternion.identity, MaterialRole.Visor);
        MakePart("Chest status lamp one", PrimitiveType.Sphere, bodyRoot,
            new Vector3(-0.072f, 1.045f, 0.26f), new Vector3(0.035f, 0.035f, 0.02f), Quaternion.identity, MaterialRole.Glow);
        MakePart("Chest status lamp two", PrimitiveType.Sphere, bodyRoot,
            new Vector3(0f, 1.045f, 0.26f), new Vector3(0.035f, 0.035f, 0.02f), Quaternion.identity, MaterialRole.Accent);
        MakePart("Chest status lamp three", PrimitiveType.Sphere, bodyRoot,
            new Vector3(0.072f, 1.045f, 0.26f), new Vector3(0.035f, 0.035f, 0.02f), Quaternion.identity, MaterialRole.Glow);
        MakePart("Chest utility clip", PrimitiveType.Cube, bodyRoot,
            new Vector3(0.205f, 1.06f, 0.12f), new Vector3(0.035f, 0.19f, 0.045f), Quaternion.identity, MaterialRole.Metal);

        // Collar and pressure helmet with a curved, tinted face shield.
        MakePart("Helmet collar", PrimitiveType.Cylinder, bodyRoot,
            new Vector3(0f, 1.43f, 0f), new Vector3(0.34f, 0.09f, 0.34f), Quaternion.identity, MaterialRole.Metal);
        helmetPivot = new GameObject("Helmet and visor").transform;
        helmetPivot.SetParent(bodyRoot, false);
        helmetPivot.gameObject.layer = bodyRoot.gameObject.layer;
        helmetPivot.localPosition = new Vector3(0f, 1.64f, 0f);
        MakePart("Helmet shell", PrimitiveType.Sphere, helmetPivot,
            Vector3.zero, new Vector3(0.48f, 0.43f, 0.45f), Quaternion.identity, MaterialRole.Suit);
        MakePart("Visor rim", PrimitiveType.Sphere, helmetPivot,
            new Vector3(0f, -0.015f, 0.175f), new Vector3(0.39f, 0.255f, 0.25f), Quaternion.identity, MaterialRole.Accent);
        MakePart("Reflective visor", PrimitiveType.Sphere, helmetPivot,
            new Vector3(0f, -0.01f, 0.205f), new Vector3(0.35f, 0.215f, 0.23f), Quaternion.identity, MaterialRole.Visor);
        MakePart("Visor highlight", PrimitiveType.Cube, helmetPivot,
            new Vector3(-0.10f, 0.075f, 0.403f), new Vector3(0.115f, 0.018f, 0.008f),
            Quaternion.Euler(0f, 0f, -18f), MaterialRole.Glow);
        for (int side = -1; side <= 1; side += 2)
        {
            MakePart("Helmet hinge", PrimitiveType.Cylinder, helmetPivot,
                new Vector3(side * 0.215f, -0.02f, 0.015f), new Vector3(0.07f, 0.06f, 0.07f),
                Quaternion.Euler(0f, 0f, 90f), MaterialRole.Metal);
            MakePart("Helmet beacon", PrimitiveType.Sphere, helmetPivot,
                new Vector3(side * 0.18f, 0.24f, 0.045f), new Vector3(0.045f, 0.035f, 0.035f),
                Quaternion.identity, MaterialRole.Glow);
        }

        // Articulated arms and legs give remote players a readable silhouette while moving.
        leftArmPivot = BuildArm(-1);
        rightArmPivot = BuildArm(1);
        leftLegPivot = BuildLeg(-1);
        rightLegPivot = BuildLeg(1);
    }

    private Transform BuildArm(int side)
    {
        Transform pivot = new GameObject(side < 0 ? "Left arm pivot" : "Right arm pivot").transform;
        pivot.SetParent(bodyRoot, false);
        pivot.gameObject.layer = bodyRoot.gameObject.layer;
        pivot.localPosition = new Vector3(side * 0.29f, 1.31f, 0.015f);

        CreateSegment("Upper pressure sleeve", pivot, Vector3.zero,
            new Vector3(side * 0.045f, -0.30f, 0.015f), 0.125f, MaterialRole.Suit);
        MakePart("Elbow reinforcement", PrimitiveType.Sphere, pivot,
            new Vector3(side * 0.045f, -0.31f, 0.02f), new Vector3(0.14f, 0.13f, 0.14f), Quaternion.identity, MaterialRole.Secondary);
        CreateSegment("Lower pressure sleeve", pivot, new Vector3(side * 0.045f, -0.31f, 0.02f),
            new Vector3(side * 0.075f, -0.60f, 0.075f), 0.105f, MaterialRole.Suit);
        CreateSegment("Wrist seal", pivot, new Vector3(side * 0.075f, -0.57f, 0.07f),
            new Vector3(side * 0.075f, -0.63f, 0.08f), 0.112f, MaterialRole.Accent);
        MakePart("Gloved hand", PrimitiveType.Sphere, pivot,
            new Vector3(side * 0.075f, -0.69f, 0.10f), new Vector3(0.145f, 0.13f, 0.16f), Quaternion.identity, MaterialRole.Glove);
        MakePart("Glove knuckle guard", PrimitiveType.Cube, pivot,
            new Vector3(side * 0.075f, -0.66f, 0.17f), new Vector3(0.10f, 0.045f, 0.035f), Quaternion.identity, MaterialRole.Secondary);
        return pivot;
    }

    private Transform BuildLeg(int side)
    {
        Transform pivot = new GameObject(side < 0 ? "Left leg pivot" : "Right leg pivot").transform;
        pivot.SetParent(bodyRoot, false);
        pivot.gameObject.layer = bodyRoot.gameObject.layer;
        pivot.localPosition = new Vector3(side * 0.14f, 0.78f, 0f);

        CreateSegment("Upper pressure leg", pivot, Vector3.zero, new Vector3(0f, -0.38f, 0f),
            0.125f, MaterialRole.Suit);
        MakePart("Knee guard", PrimitiveType.Sphere, pivot,
            new Vector3(0f, -0.39f, 0.055f), new Vector3(0.18f, 0.16f, 0.10f), Quaternion.identity, MaterialRole.Secondary);
        CreateSegment("Lower pressure leg", pivot, new Vector3(0f, -0.39f, 0f), new Vector3(0f, -0.72f, 0.015f),
            0.11f, MaterialRole.Suit);
        MakePart("Boot", PrimitiveType.Cube, pivot,
            new Vector3(0f, -0.79f, 0.085f), new Vector3(0.23f, 0.16f, 0.36f), Quaternion.identity, MaterialRole.Dark);
        MakePart("Boot toe cap", PrimitiveType.Cube, pivot,
            new Vector3(0f, -0.79f, 0.22f), new Vector3(0.19f, 0.07f, 0.08f), Quaternion.identity, MaterialRole.Accent);
        return pivot;
    }

    private void BuildFirstPersonArms()
    {
        if (cameraMount == null)
            return;

        firstPersonRoot = new GameObject("First-person suit gloves").transform;
        firstPersonRoot.SetParent(cameraMount, false);
        firstPersonRoot.gameObject.layer = cameraMount.gameObject.layer;
        firstPersonRoot.localPosition = Vector3.zero;
        firstPersonRoot.localRotation = Quaternion.identity;
        firstPersonRoot.localScale = Vector3.one;

        int cameraLayer = cameraMount.gameObject.layer;
        CreateFirstPersonArm(-1, cameraLayer);
        CreateFirstPersonArm(1, cameraLayer);
    }

    private void CreateFirstPersonArm(int side, int layer)
    {
        float sign = side;
        Vector3 shoulder = new Vector3(sign * 0.36f, -0.37f, 0.64f);
        Vector3 wrist = new Vector3(sign * 0.20f, -0.62f, 0.88f);
        GameObject sleeve = CreateSegment("First-person " + (side < 0 ? "left" : "right") + " sleeve",
            firstPersonRoot, shoulder, wrist, 0.105f, MaterialRole.Suit);
        sleeve.layer = layer;
        MakePart("First-person wrist seal", PrimitiveType.Cylinder, firstPersonRoot,
            wrist, new Vector3(0.105f, 0.055f, 0.105f), Quaternion.Euler(0f, 0f, side * 55f), MaterialRole.Accent, layer);
        MakePart("First-person glove", PrimitiveType.Sphere, firstPersonRoot,
            wrist + new Vector3(sign * -0.015f, -0.055f, 0.075f), new Vector3(0.15f, 0.12f, 0.17f), Quaternion.identity, MaterialRole.Glove, layer);
    }

    private void BuildReticle()
    {
        if (reticleCanvas != null)
            Destroy(reticleCanvas);

        reticleCanvas = new GameObject("Astronaut aiming reticle", typeof(RectTransform), typeof(Canvas), typeof(CanvasScaler));
        Canvas canvas = reticleCanvas.GetComponent<Canvas>();
        canvas.renderMode = RenderMode.ScreenSpaceOverlay;
        canvas.sortingOrder = 30;
        CanvasScaler scaler = reticleCanvas.GetComponent<CanvasScaler>();
        scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        scaler.referenceResolution = new Vector2(1920f, 1080f);
        scaler.matchWidthOrHeight = 1f;

        Color outline = new Color(0.01f, 0.04f, 0.055f, 0.8f);
        Color center = new Color(0.79f, 0.98f, 1f, 0.96f);
        CreateReticleImage(new Vector2(-8f, 0f), new Vector2(8f, 3f), outline);
        CreateReticleImage(new Vector2(8f, 0f), new Vector2(8f, 3f), outline);
        CreateReticleImage(new Vector2(0f, 8f), new Vector2(3f, 8f), outline);
        CreateReticleImage(new Vector2(0f, -8f), new Vector2(3f, 8f), outline);
        CreateReticleImage(new Vector2(-8f, 0f), new Vector2(5f, 1.5f), center);
        CreateReticleImage(new Vector2(8f, 0f), new Vector2(5f, 1.5f), center);
        CreateReticleImage(new Vector2(0f, 8f), new Vector2(1.5f, 5f), center);
        CreateReticleImage(new Vector2(0f, -8f), new Vector2(1.5f, 5f), center);
        CreateReticleImage(Vector2.zero, new Vector2(2.5f, 2.5f), new Color(0.42f, 0.94f, 0.91f, 1f));
    }

    private void CreateReticleImage(Vector2 position, Vector2 size, Color color)
    {
        GameObject imageObject = new GameObject("Reticle segment", typeof(RectTransform), typeof(Image));
        imageObject.transform.SetParent(reticleCanvas.transform, false);
        RectTransform rect = imageObject.GetComponent<RectTransform>();
        rect.anchorMin = rect.anchorMax = new Vector2(0.5f, 0.5f);
        rect.pivot = new Vector2(0.5f, 0.5f);
        rect.anchoredPosition = position;
        rect.sizeDelta = size;
        Image image = imageObject.GetComponent<Image>();
        if (whiteSprite == null)
            whiteSprite = Sprite.Create(Texture2D.whiteTexture, new Rect(0f, 0f, 1f, 1f), new Vector2(0.5f, 0.5f));
        image.sprite = whiteSprite;
        image.color = color;
        image.raycastTarget = false;
    }

    private void CreateNameplate(string displayName)
    {
        GameObject labelObject = new GameObject("Player callsign");
        labelObject.layer = gameObject.layer;
        nameplate = labelObject.transform;
        nameplate.SetParent(transform, false);
        nameplate.localPosition = new Vector3(0f, 2.08f, 0f);

        nameText = labelObject.AddComponent<TextMesh>();
        nameText.text = displayName.ToUpperInvariant();
        nameText.anchor = TextAnchor.MiddleCenter;
        nameText.alignment = TextAlignment.Center;
        nameText.characterSize = 0.075f;
        nameText.fontSize = 42;
        nameText.color = new Color(0.92f, 0.97f, 1f, 1f);
        Font builtInFont = Resources.GetBuiltinResource<Font>("Arial.ttf");
        if (builtInFont != null)
        {
            nameText.font = builtInFont;
            MeshRenderer textRenderer = labelObject.GetComponent<MeshRenderer>();
            if (textRenderer != null)
                textRenderer.sharedMaterial = builtInFont.material;
        }
    }

    private void FaceNameplateToCamera()
    {
        if (nameplate == null || Camera.main == null)
            return;

        Vector3 towardCamera = Camera.main.transform.position - nameplate.position;
        if (towardCamera.sqrMagnitude > 0.001f)
            nameplate.rotation = Quaternion.LookRotation(towardCamera, Vector3.up);
    }

    private void AnimateRemoteAvatar()
    {
        float stride = Mathf.Sin(Time.unscaledTime * 10f) * 32f * movementBlend;
        float armSwing = -stride * 0.65f;
        if (leftLegPivot != null)
            leftLegPivot.localRotation = Quaternion.Euler(stride, 0f, 0f);
        if (rightLegPivot != null)
            rightLegPivot.localRotation = Quaternion.Euler(-stride, 0f, 0f);
        if (leftArmPivot != null)
            leftArmPivot.localRotation = Quaternion.Euler(armSwing, 0f, -4f);
        if (rightArmPivot != null)
            rightArmPivot.localRotation = Quaternion.Euler(-armSwing, 0f, 4f);
        if (bodyRoot != null)
            bodyRoot.localPosition = Vector3.up * (Mathf.Abs(Mathf.Sin(Time.unscaledTime * 10f)) * 0.025f * movementBlend);
    }

    private void ApplyMaterials()
    {
        Material[] materials = GetMaterials(skinIndex);
        foreach (KeyValuePair<Renderer, MaterialRole> part in partRoles)
        {
            if (part.Key != null)
                part.Key.sharedMaterial = materials[(int)part.Value];
        }
    }

    private GameObject MakePart(string partName, PrimitiveType primitive, Transform parent, Vector3 localPosition,
        Vector3 localScale, Quaternion localRotation, MaterialRole role, int? overrideLayer = null)
    {
        GameObject part = GameObject.CreatePrimitive(primitive);
        part.name = partName;
        part.transform.SetParent(parent, false);
        part.transform.localPosition = localPosition;
        part.transform.localRotation = localRotation;
        part.transform.localScale = localScale;
        part.layer = overrideLayer.HasValue ? overrideLayer.Value : parent.gameObject.layer;

        Collider partCollider = part.GetComponent<Collider>();
        if (partCollider != null)
        {
            partCollider.enabled = false;
            Destroy(partCollider);
        }

        Renderer renderer = part.GetComponent<Renderer>();
        if (renderer != null)
        {
            renderer.sharedMaterial = GetMaterials(skinIndex)[(int)role];
            partRoles[renderer] = role;
        }
        return part;
    }

    private GameObject CreateSegment(string partName, Transform parent, Vector3 localStart, Vector3 localEnd,
        float radius, MaterialRole role)
    {
        Vector3 direction = localEnd - localStart;
        float length = direction.magnitude;
        Quaternion rotation = length > 0.0001f ? Quaternion.FromToRotation(Vector3.up, direction / length) : Quaternion.identity;
        float halfHeight = Mathf.Max(radius, length * 0.5f + radius);
        return MakePart(partName, PrimitiveType.Capsule, parent, (localStart + localEnd) * 0.5f,
            new Vector3(radius * 2f, halfHeight, radius * 2f), rotation, role);
    }

    private GameObject CreateSegment(string partName, Transform parent, Vector3 localStart, Vector3 localEnd,
        float radius, MaterialRole role, int layer)
    {
        Vector3 direction = localEnd - localStart;
        float length = direction.magnitude;
        Quaternion rotation = length > 0.0001f ? Quaternion.FromToRotation(Vector3.up, direction / length) : Quaternion.identity;
        float halfHeight = Mathf.Max(radius, length * 0.5f + radius);
        GameObject part = MakePart(partName, PrimitiveType.Capsule, parent, (localStart + localEnd) * 0.5f,
            new Vector3(radius * 2f, halfHeight, radius * 2f), rotation, role, layer);
        return part;
    }

    private static Material[] GetMaterials(int index)
    {
        index = Mathf.Clamp(index, 0, AstronautSkinCatalog.SkinCount - 1);
        Material[] cached;
        if (MaterialCache.TryGetValue(index, out cached) && cached != null && cached.Length == MaterialRoles.Length)
            return cached;

        AstronautSkinCatalog.SkinData skin = AstronautSkinCatalog.Get(index);
        Material[] materials = new Material[MaterialRoles.Length];
        for (int i = 0; i < MaterialRoles.Length; i++)
        {
            MaterialRole role = MaterialRoles[i];
            Color color;
            switch (role)
            {
                case MaterialRole.Accent: color = skin.Accent; break;
                case MaterialRole.Secondary: color = skin.Secondary; break;
                case MaterialRole.Dark: color = skin.Dark; break;
                case MaterialRole.Visor: color = skin.Visor; break;
                case MaterialRole.Glow: color = skin.Glow; break;
                case MaterialRole.Metal: color = Color.Lerp(skin.Secondary, Color.white, 0.38f); break;
                case MaterialRole.Glove: color = Color.Lerp(skin.Suit, Color.white, 0.24f); break;
                default: color = skin.Suit; break;
            }

            Shader shader = Shader.Find("Universal Render Pipeline/Lit");
            if (shader == null)
                shader = Shader.Find("Standard");
            if (shader == null)
                shader = Shader.Find("Unlit/Color");
            if (shader == null)
                continue;

            Material material = new Material(shader);
            material.name = "Astronaut " + role + " - " + skin.Name;
            material.enableInstancing = true;
            if (material.HasProperty("_BaseColor"))
                material.SetColor("_BaseColor", color);
            if (material.HasProperty("_Color"))
                material.SetColor("_Color", color);
            if (material.HasProperty("_Metallic"))
                material.SetFloat("_Metallic", role == MaterialRole.Visor || role == MaterialRole.Metal ? 0.52f : 0.06f);
            if (material.HasProperty("_Smoothness"))
                material.SetFloat("_Smoothness", role == MaterialRole.Visor ? 0.93f : 0.48f);
            if (material.HasProperty("_Glossiness"))
                material.SetFloat("_Glossiness", role == MaterialRole.Visor ? 0.93f : 0.48f);

            if (role == MaterialRole.Suit)
            {
                Texture2D fabric = Resources.Load<Texture2D>("AstronautSuitFabric");
                if (fabric != null)
                {
                    if (material.HasProperty("_BaseMap"))
                        material.SetTexture("_BaseMap", fabric);
                    if (material.HasProperty("_MainTex"))
                        material.SetTexture("_MainTex", fabric);
                }
                Texture2D fabricNormal = Resources.Load<Texture2D>("AstronautSuitNormal");
                if (fabricNormal != null && material.HasProperty("_BumpMap"))
                {
                    material.SetTexture("_BumpMap", fabricNormal);
                    if (material.HasProperty("_BumpScale"))
                        material.SetFloat("_BumpScale", 0.24f);
                    material.EnableKeyword("_NORMALMAP");
                }
            }
            if (role == MaterialRole.Glow)
            {
                if (material.HasProperty("_EmissionColor"))
                    material.SetColor("_EmissionColor", color * 0.45f);
                material.EnableKeyword("_EMISSION");
            }
            materials[i] = material;
        }

        MaterialCache[index] = materials;
        return materials;
    }

    private void OnDestroy()
    {
        if (firstPersonRoot != null)
            Destroy(firstPersonRoot.gameObject);
        // Cached materials are intentionally kept for the scene lifetime so player clones
        // never create a material per renderer or per frame.
    }
}
