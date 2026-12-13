using UnityEngine;
using UnityEngine.UI;

/// <summary>
/// Builds the entire mobile touch UI at runtime — no scene editing needed.
/// Layout (landscape):
///   bottom-left  : floating virtual joystick (move)
///   right side   : drag anywhere to look (TouchLookArea, behind buttons)
///   bottom-right : ATK (big), JUMP, E (interact), ALT
///   top-right    : INV (inventory toggle)
/// The Canvas uses "Scale With Screen Size" so it adapts to any phone.
/// On desktop the controls are hidden unless <see cref="forceShowOnDesktop"/> is true.
/// </summary>
public class MobileControlsUI : MonoBehaviour
{
    [Header("Behaviour")]
    public bool forceShowOnDesktop = false;
    public bool hideWhenInventoryOpen = true;

    private GameObject canvasGo;
    private VirtualJoystick joystick;
    private GameObject rotateBtn;

    void Start()
    {
        bool show = forceShowOnDesktop || MobileInputManager.IsMobilePlatform;
        if (!show)
        {
            gameObject.SetActive(false);
            return;
        }
        Build();
        Subscribe();
    }

    void OnDestroy()
    {
        Unsubscribe();
    }

    void Subscribe()
    {
        if (MobileInputManager.instance == null) return;
        MobileInputManager.instance.OnJumpPressed += DoJump;
        MobileInputManager.instance.OnAttackPressed += DoAttack;
        MobileInputManager.instance.OnAltAttackPressed += DoAltAttack;
        MobileInputManager.instance.OnInteractPressed += DoInteract;
        MobileInputManager.instance.OnInventoryPressed += DoInventory;
    }

    void Unsubscribe()
    {
        if (MobileInputManager.instance == null) return;
        MobileInputManager.instance.OnJumpPressed -= DoJump;
        MobileInputManager.instance.OnAttackPressed -= DoAttack;
        MobileInputManager.instance.OnAltAttackPressed -= DoAltAttack;
        MobileInputManager.instance.OnInteractPressed -= DoInteract;
        MobileInputManager.instance.OnInventoryPressed -= DoInventory;
    }

    // ---- Actions (null-safe: objects may not exist in Menu scene) ----
    void DoJump()
    {
        var pc = PlayerController.instance;
        if (pc != null) pc.TouchJump();
    }

    void DoAttack()
    {
        if (EquipManager.instance != null) EquipManager.instance.Attack();
    }

    void DoAltAttack()
    {
        if (EquipManager.instance != null) EquipManager.instance.AltAttack();
    }

    void DoInteract()
    {
        var im = FindObjectOfType<InteractionManager>();
        if (im != null) im.Interact();
    }

    void DoInventory()
    {
        if (Inventory.instance != null) Inventory.instance.Toggle();
    }

    void Update()
    {
        if (canvasGo == null) return;
        // Hide gameplay buttons while inventory/craft/build windows are open
        // so the player can tap slots without moving the camera.
        bool invOpen = Inventory.instance != null && Inventory.instance.isOpen();
        canvasGo.SetActive(!hideWhenInventoryOpen || !invOpen);

        // Rotate button only while a building is being placed
        if (rotateBtn != null)
            rotateBtn.SetActive(EquipBuildingKit.instance != null && EquipBuildingKit.instance.IsBuilding);
    }

    // ---- UI construction ----
    void Build()
    {
        canvasGo = new GameObject("MobileControlsCanvas");
        canvasGo.transform.SetParent(transform, false);

        var canvas = canvasGo.AddComponent<Canvas>();
        canvas.renderMode = RenderMode.ScreenSpaceOverlay;
        canvas.sortingOrder = 100;

        var scaler = canvasGo.AddComponent<CanvasScaler>();
        scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        scaler.referenceResolution = new Vector2(1920f, 1080f);
        scaler.matchWidthOrHeight = 0.5f;

        canvasGo.AddComponent<GraphicRaycaster>();

        // 1) Look area — full screen, added FIRST so it sits behind buttons
        var lookGo = new GameObject("TouchLookArea");
        lookGo.transform.SetParent(canvasGo.transform, false);
        var lookRt = lookGo.AddComponent<RectTransform>();
        lookRt.anchorMin = new Vector2(0.35f, 0f);
        lookRt.anchorMax = new Vector2(1f, 1f);
        lookRt.offsetMin = Vector2.zero;
        lookRt.offsetMax = Vector2.zero;
        lookGo.AddComponent<Image>().color = new Color(1, 1, 1, 0);
        lookGo.AddComponent<TouchLookArea>();

        // 2) Joystick — bottom-left
        var joyGo = new GameObject("VirtualJoystick");
        joyGo.transform.SetParent(canvasGo.transform, false);
        var joyRt = joyGo.AddComponent<RectTransform>();
        joyRt.anchorMin = new Vector2(0f, 0f);
        joyRt.anchorMax = new Vector2(0f, 0f);
        joyRt.pivot = new Vector2(0.5f, 0.5f);
        joyRt.anchoredPosition = new Vector2(220f, 220f);
        joyRt.sizeDelta = new Vector2(260f, 260f);

        var bgImg = joyGo.AddComponent<Image>();
        bgImg.color = new Color(0.15f, 0.15f, 0.15f, 0.35f);
        bgImg.sprite = MobileButtonCircle(256);

        var knobGo = new GameObject("Knob");
        knobGo.transform.SetParent(joyGo.transform, false);
        var knobRt = knobGo.AddComponent<RectTransform>();
        knobRt.anchorMin = knobRt.anchorMax = new Vector2(0.5f, 0.5f);
        knobRt.sizeDelta = new Vector2(110f, 110f);
        var knobImg = knobGo.AddComponent<Image>();
        knobImg.color = new Color(1f, 1f, 1f, 0.55f);
        knobImg.sprite = MobileButtonCircle(128);

        joystick = joyGo.AddComponent<VirtualJoystick>();
        joystick.background = joyRt;
        joystick.knob = knobRt;
        joystick.radius = 70f;

        // 3) Action buttons — bottom-right cluster
        AddButton("ATK", new Vector2(150f, 150f), new Vector2(-170f, 190f),
            new Color(0.65f, 0.15f, 0.15f, 0.6f), () => MobileInputManager.instance?.PressAttack());
        AddButton("JUMP", new Vector2(110f, 110f), new Vector2(-340f, 110f),
            new Color(0.15f, 0.15f, 0.15f, 0.55f), () => MobileInputManager.instance?.PressJump());
        AddButton("E", new Vector2(110f, 110f), new Vector2(-60f, 360f),
            new Color(0.15f, 0.4f, 0.15f, 0.6f), () => MobileInputManager.instance?.PressInteract());
        AddButton("ALT", new Vector2(110f, 110f), new Vector2(-330f, 300f),
            new Color(0.15f, 0.15f, 0.15f, 0.55f), () => MobileInputManager.instance?.PressAltAttack());

        // 3b) Rotate button (only visible while placing a building)
        rotateBtn = AddButton("ROT", new Vector2(110f, 110f), new Vector2(-60f, 230f),
            new Color(0.15f, 0.3f, 0.55f, 0.65f), () =>
            {
                var kit = EquipBuildingKit.instance;
                if (kit != null) kit.TouchRotate();
            });
        rotateBtn.SetActive(false);

        // 4) Inventory — top-right
        AddButton("INV", new Vector2(100f, 100f), new Vector2(-110f, -110f),
            new Color(0.15f, 0.15f, 0.15f, 0.55f), () => MobileInputManager.instance?.PressInventory(),
            anchorTopRight: true);
    }

    GameObject AddButton(string label, Vector2 size, Vector2 anchoredPos, Color color,
                   System.Action onPressed, bool anchorTopRight = false)
    {
        var btn = MobileButton.Create(label, size, color, onPressed);
        btn.transform.SetParent(canvasGo.transform, false);
        var rt = btn.GetComponent<RectTransform>();
        if (anchorTopRight)
        {
            rt.anchorMin = rt.anchorMax = new Vector2(1f, 1f);
            rt.pivot = new Vector2(0.5f, 0.5f);
        }
        else
        {
            rt.anchorMin = rt.anchorMax = new Vector2(1f, 0f);
            rt.pivot = new Vector2(0.5f, 0.5f);
        }
        rt.anchoredPosition = anchoredPos;
        return btn.gameObject;
    }

    static Sprite MobileButtonCircle(int size)
    {
        var tex = new Texture2D(size, size, TextureFormat.RGBA32, false);
        Vector2 center = new Vector2(size / 2f, size / 2f);
        float radius = size / 2f - 2f;
        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                float d = Vector2.Distance(new Vector2(x, y), center);
                float a = d <= radius ? 1f : 0f;
                if (d > radius - 4f) a = Mathf.Clamp01((radius - d) / 4f);
                tex.SetPixel(x, y, new Color(1f, 1f, 1f, a));
            }
        }
        tex.Apply();
        return Sprite.Create(tex, new Rect(0, 0, size, size), new Vector2(0.5f, 0.5f));
    }
}
