using UnityEngine;
using UnityEngine.Events;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

/// <summary>
/// Runtime touch controls for the Android/iOS build. The controls are generated at runtime so
/// they do not alter the desktop HUD or require hand-authored per-resolution canvases.
/// </summary>
public sealed class MobileTouchControls : MonoBehaviour
{
    private const int NoPointer = int.MinValue;
    private const float ReferenceWidth = 1920f;
    private const float ReferenceHeight = 1080f;

    private PlayerController player;
    private EquipManager equipManager;
    private Inventory inventory;
    private InteractionManager interactionManager;
    private CraftingWindow craftingWindow;
    private BuildingWindow buildingWindow;

    private RectTransform safeArea;
    private RectTransform joystickRect;
    private RectTransform joystickKnob;
    private GameObject gameplayControls;
    private GameObject systemControls;
    private GameObject lookArea;
    private GameObject interactButton;
    private GameObject attackButton;
    private GameObject jumpButton;
    private GameObject rotateButton;
    private GameObject buildButton;
    private GameObject inventoryButton;
    private GameObject pauseButton;
    private GameObject pauseOverlay;
    private Text attackButtonLabel;

    private int joystickPointerId = NoPointer;
    private int lookPointerId = NoPointer;
    private Vector2 lastLookPosition;
    private Vector2 moveInput;
    private bool isPaused;
    private bool controlsWereBlocked;
    private int lastScreenWidth;
    private int lastScreenHeight;
    private Rect lastSafeArea;

    private Sprite uiSprite;
    private Sprite knobSprite;
    private Font uiFont;

    private void Start()
    {
        if (!Application.isMobilePlatform)
        {
            enabled = false;
            return;
        }

        player = GetComponent<PlayerController>();
        equipManager = GetComponent<EquipManager>();
        inventory = GetComponent<Inventory>();
        interactionManager = GetComponent<InteractionManager>();
        craftingWindow = FindObjectOfType<CraftingWindow>(true);
        buildingWindow = FindObjectOfType<BuildingWindow>(true);

        if (player == null || equipManager == null || inventory == null)
        {
            Debug.LogError("Mobile controls need PlayerController, EquipManager and Inventory on the player.");
            enabled = false;
            return;
        }

        ApplyMobileSettings();
        EnsureEventSystem();
        BuildCanvas();
        UpdateSafeArea(true);
        RefreshControls();
    }

    private void Update()
    {
        if (Keyboard.current != null && Keyboard.current.escapeKey.wasPressedThisFrame)
        {
            TogglePause();
        }

        UpdateSafeArea(false);
        RefreshControls();
    }

    private void OnApplicationPause(bool paused)
    {
        if (paused && Application.isMobilePlatform && !isPaused)
        {
            PauseGame();
        }
    }

    private void OnApplicationFocus(bool hasFocus)
    {
        if (!hasFocus)
        {
            ResetTouchInput();
        }
    }

    private void OnDestroy()
    {
        if (isPaused)
        {
            Time.timeScale = 1f;
        }
    }

    private void ApplyMobileSettings()
    {
        Screen.sleepTimeout = SleepTimeout.NeverSleep;
        Application.targetFrameRate = 60;
        QualitySettings.vSyncCount = 0;
        QualitySettings.antiAliasing = 0;
        QualitySettings.shadowDistance = Mathf.Min(QualitySettings.shadowDistance, 30f);
        QualitySettings.shadowResolution = ShadowResolution.Low;
        QualitySettings.lodBias = Mathf.Min(QualitySettings.lodBias, 1f);
        QualitySettings.anisotropicFiltering = AnisotropicFiltering.Disable;
        QualitySettings.realtimeReflectionProbes = false;

        // The original scenes were laid out for 16:9. Match height on phones so UI does not
        // become oversized and get clipped on wide landscape displays.
        CanvasScaler[] scalers = FindObjectsOfType<CanvasScaler>();
        for (int i = 0; i < scalers.Length; i++)
        {
            if (scalers[i].uiScaleMode == CanvasScaler.ScaleMode.ScaleWithScreenSize)
            {
                scalers[i].matchWidthOrHeight = 1f;
            }
        }
    }

    private static void EnsureEventSystem()
    {
        if (EventSystem.current == null)
        {
            GameObject eventSystemObject = new GameObject("Mobile EventSystem", typeof(EventSystem), typeof(StandaloneInputModule));
            eventSystemObject.name = "Mobile EventSystem";
            return;
        }

        if (EventSystem.current.GetComponent<BaseInputModule>() == null)
        {
            EventSystem.current.gameObject.AddComponent<StandaloneInputModule>();
        }
    }

    private void BuildCanvas()
    {
        uiSprite = LoadBuiltinSprite("UI/Skin/UISprite.psd");
        knobSprite = LoadBuiltinSprite("UI/Skin/Knob.psd");
        uiFont = LoadBuiltinFont();

        GameObject canvasObject = new GameObject(
            "Mobile Controls Canvas",
            typeof(RectTransform),
            typeof(Canvas),
            typeof(CanvasScaler),
            typeof(GraphicRaycaster));
        canvasObject.layer = 5;

        Canvas canvas = canvasObject.GetComponent<Canvas>();
        canvas.renderMode = RenderMode.ScreenSpaceOverlay;
        canvas.overrideSorting = true;
        canvas.sortingOrder = 50;

        CanvasScaler scaler = canvasObject.GetComponent<CanvasScaler>();
        scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        scaler.referenceResolution = new Vector2(ReferenceWidth, ReferenceHeight);
        scaler.screenMatchMode = CanvasScaler.ScreenMatchMode.MatchWidthOrHeight;
        scaler.matchWidthOrHeight = 1f;
        scaler.referencePixelsPerUnit = 100f;

        safeArea = CreateRect("Safe Area", canvasObject.transform);
        safeArea.anchorMin = Vector2.zero;
        safeArea.anchorMax = Vector2.one;
        safeArea.offsetMin = Vector2.zero;
        safeArea.offsetMax = Vector2.zero;

        RectTransform gameplayRect = CreateRect("Gameplay Controls", safeArea);
        gameplayRect.anchorMin = Vector2.zero;
        gameplayRect.anchorMax = Vector2.one;
        gameplayRect.offsetMin = Vector2.zero;
        gameplayRect.offsetMax = Vector2.zero;
        gameplayControls = gameplayRect.gameObject;

        RectTransform systemRect = CreateRect("System Controls", safeArea);
        systemRect.anchorMin = Vector2.zero;
        systemRect.anchorMax = Vector2.one;
        systemRect.offsetMin = Vector2.zero;
        systemRect.offsetMax = Vector2.zero;
        systemControls = systemRect.gameObject;

        // This transparent zone receives drags on the right half of the screen. It is created
        // first so the actual buttons, added afterwards, remain above it in the raycast order.
        lookArea = CreateImage(
            "Look Area",
            gameplayControls.transform,
            new Vector2(0.39f, 0f),
            new Vector2(1f, 1f),
            Vector2.zero,
            Vector2.zero,
            new Color(1f, 1f, 1f, 0.001f),
            true).gameObject;
        AddPointerTrigger(lookArea, EventTriggerType.PointerDown, OnLookPointerDown);
        AddPointerTrigger(lookArea, EventTriggerType.Drag, OnLookDrag);
        AddPointerTrigger(lookArea, EventTriggerType.PointerUp, OnLookPointerUp);
        AddPointerTrigger(lookArea, EventTriggerType.EndDrag, OnLookPointerUp);

        Image joystickImage = CreateImage(
            "Move Joystick",
            gameplayControls.transform,
            Vector2.zero,
            Vector2.zero,
            new Vector2(0.5f, 0.5f),
            new Vector2(160f, 155f),
            new Color(0.04f, 0.08f, 0.12f, 0.42f),
            true);
        joystickRect = joystickImage.rectTransform;
        joystickRect.anchorMin = Vector2.zero;
        joystickRect.anchorMax = Vector2.zero;
        joystickRect.pivot = new Vector2(0.5f, 0.5f);
        joystickRect.sizeDelta = new Vector2(285f, 285f);
        joystickRect.anchoredPosition = new Vector2(170f, 165f);

        Image knobImage = CreateImage(
            "Move Joystick Knob",
            joystickRect,
            new Vector2(0.5f, 0.5f),
            new Vector2(0.5f, 0.5f),
            new Vector2(0.5f, 0.5f),
            new Vector2(118f, 118f),
            new Color(0.8f, 0.9f, 1f, 0.62f),
            false);
        if (knobSprite != null)
        {
            knobImage.sprite = knobSprite;
            knobImage.type = Image.Type.Simple;
        }
        joystickKnob = knobImage.rectTransform;
        AddPointerTrigger(joystickImage.gameObject, EventTriggerType.PointerDown, OnJoystickPointerDown);
        AddPointerTrigger(joystickImage.gameObject, EventTriggerType.Drag, OnJoystickDrag);
        AddPointerTrigger(joystickImage.gameObject, EventTriggerType.PointerUp, OnJoystickPointerUp);
        AddPointerTrigger(joystickImage.gameObject, EventTriggerType.EndDrag, OnJoystickPointerUp);

        CreateLabel("Move Label", gameplayControls.transform, "MOVE", new Vector2(0f, 0f), new Vector2(0f, 0f),
            new Vector2(0.5f, 0.5f), new Vector2(160f, 34f), new Vector2(160f, 25f), 18, new Color(1f, 1f, 1f, 0.68f));

        attackButton = CreateButton(gameplayControls.transform, "Attack Button", "ATTACK",
            new Vector2(1f, 0f), new Vector2(1f, 0f), new Vector2(150f, 150f), new Vector2(-170f, 340f), 24,
            OnAttackPressed);
        attackButtonLabel = attackButton.GetComponentInChildren<Text>();

        jumpButton = CreateButton(gameplayControls.transform, "Jump Button", "JUMP",
            new Vector2(1f, 0f), new Vector2(1f, 0f), new Vector2(125f, 125f), new Vector2(-170f, 165f), 21,
            OnJumpPressed);

        interactButton = CreateButton(gameplayControls.transform, "Interact Button", "USE",
            new Vector2(1f, 0f), new Vector2(1f, 0f), new Vector2(124f, 124f), new Vector2(-335f, 165f), 21,
            OnInteractPressed);

        rotateButton = CreateButton(gameplayControls.transform, "Rotate Building Button", "ROTATE",
            new Vector2(1f, 0f), new Vector2(1f, 0f), new Vector2(115f, 115f), new Vector2(-335f, 340f), 18,
            OnRotatePressed);

        inventoryButton = CreateButton(systemControls.transform, "Inventory Button", "BAG",
            new Vector2(1f, 1f), new Vector2(1f, 1f), new Vector2(106f, 82f), new Vector2(-112f, -105f), 20,
            OnInventoryPressed);

        pauseButton = CreateButton(systemControls.transform, "Pause Button", "PAUSE",
            Vector2.up, Vector2.up, new Vector2(106f, 82f), new Vector2(112f, -105f), 18,
            TogglePause);

        buildButton = CreateButton(systemControls.transform, "Build Menu Button", "BUILD",
            new Vector2(1f, 1f), new Vector2(1f, 1f), new Vector2(106f, 82f), new Vector2(-112f, -202f), 18,
            OnBuildPressed);

        BuildPauseOverlay();
    }

    private void BuildPauseOverlay()
    {
        Image background = CreateImage(
            "Pause Overlay",
            safeArea,
            Vector2.zero,
            Vector2.one,
            new Vector2(0.5f, 0.5f),
            Vector2.zero,
            new Color(0.015f, 0.025f, 0.04f, 0.91f),
            true);
        pauseOverlay = background.gameObject;

        CreateLabel("Pause Title", pauseOverlay.transform, "PAUSED", new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f),
            new Vector2(0.5f, 0.5f), new Vector2(600f, 120f), new Vector2(0f, 205f), 56, Color.white);

        CreateButton(pauseOverlay.transform, "Resume Button", "RESUME",
            new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(330f, 92f), new Vector2(0f, 70f), 26,
            ResumeGame);
        CreateButton(pauseOverlay.transform, "Return to Menu Button", "MAIN MENU",
            new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(330f, 92f), new Vector2(0f, -45f), 24,
            ReturnToMenu);

        pauseOverlay.SetActive(false);
    }

    private void RefreshControls()
    {
        if (gameplayControls == null)
        {
            return;
        }

        bool inventoryOpen = inventory != null && inventory.isOpen();
        bool craftingOpen = craftingWindow != null && craftingWindow.gameObject.activeInHierarchy;
        bool buildingOpen = buildingWindow != null && buildingWindow.gameObject.activeInHierarchy;
        bool blocked = isPaused || inventoryOpen || craftingOpen || buildingOpen;

        if (blocked && !controlsWereBlocked)
        {
            ResetTouchInput();
        }
        controlsWereBlocked = blocked;

        SetActiveIfChanged(gameplayControls, !blocked);
        SetActiveIfChanged(systemControls, !isPaused);
        SetActiveIfChanged(pauseOverlay, isPaused);
        SetActiveIfChanged(inventoryButton, !isPaused);
        SetActiveIfChanged(pauseButton, !isPaused);

        bool buildingKitEquipped = equipManager != null && equipManager.IsBuildingKitEquipped;
        bool buildingPreviewActive = equipManager != null && equipManager.HasBuildingPreview;
        bool canShowBuildButton = buildingKitEquipped && !isPaused && !inventoryOpen && !craftingOpen;
        SetActiveIfChanged(buildButton, canShowBuildButton);

        if (attackButtonLabel != null)
        {
            attackButtonLabel.text = buildingPreviewActive ? "PLACE" : "ATTACK";
        }

        SetActiveIfChanged(attackButton, !blocked && equipManager != null && equipManager.currentEquip != null);
        SetActiveIfChanged(jumpButton, !blocked);
        SetActiveIfChanged(interactButton, !blocked && interactionManager != null && interactionManager.HasInteractable);
        SetActiveIfChanged(rotateButton, !blocked && buildingPreviewActive);
    }

    private void UpdateSafeArea(bool force)
    {
        if (safeArea == null || Screen.width <= 0 || Screen.height <= 0)
        {
            return;
        }

        Rect currentSafeArea = Screen.safeArea;
        if (!force && lastScreenWidth == Screen.width && lastScreenHeight == Screen.height && lastSafeArea == currentSafeArea)
        {
            return;
        }

        lastScreenWidth = Screen.width;
        lastScreenHeight = Screen.height;
        lastSafeArea = currentSafeArea;
        safeArea.anchorMin = new Vector2(currentSafeArea.xMin / Screen.width, currentSafeArea.yMin / Screen.height);
        safeArea.anchorMax = new Vector2(currentSafeArea.xMax / Screen.width, currentSafeArea.yMax / Screen.height);
        safeArea.offsetMin = Vector2.zero;
        safeArea.offsetMax = Vector2.zero;
    }

    private static Sprite LoadBuiltinSprite(string resourcePath)
    {
        try
        {
            return UnityEngine.Resources.GetBuiltinResource<Sprite>(resourcePath);
        }
        catch
        {
            return null;
        }
    }

    private static Font LoadBuiltinFont()
    {
        try
        {
            return UnityEngine.Resources.GetBuiltinResource<Font>("Arial.ttf");
        }
        catch
        {
            return null;
        }
    }

    private Image CreateImage(
        string objectName,
        Transform parent,
        Vector2 anchorMin,
        Vector2 anchorMax,
        Vector2 pivot,
        Vector2 size,
        Color color,
        bool raycastTarget)
    {
        GameObject imageObject = new GameObject(objectName, typeof(RectTransform), typeof(CanvasRenderer), typeof(Image));
        imageObject.layer = 5;
        RectTransform rect = imageObject.GetComponent<RectTransform>();
        rect.SetParent(parent, false);
        rect.anchorMin = anchorMin;
        rect.anchorMax = anchorMax;
        rect.pivot = pivot;
        rect.sizeDelta = size;

        Image image = imageObject.GetComponent<Image>();
        image.sprite = uiSprite;
        image.type = uiSprite != null ? Image.Type.Sliced : Image.Type.Simple;
        image.color = color;
        image.raycastTarget = raycastTarget;
        return image;
    }

    private RectTransform CreateRect(string objectName, Transform parent)
    {
        GameObject rectObject = new GameObject(objectName, typeof(RectTransform));
        rectObject.layer = 5;
        RectTransform rect = rectObject.GetComponent<RectTransform>();
        rect.SetParent(parent, false);
        return rect;
    }

    private GameObject CreateButton(
        Transform parent,
        string objectName,
        string label,
        Vector2 anchorMin,
        Vector2 anchorMax,
        Vector2 size,
        Vector2 anchoredPosition,
        int fontSize,
        UnityAction onClick)
    {
        Image image = CreateImage(objectName, parent, anchorMin, anchorMax, new Vector2(0.5f, 0.5f), size,
            new Color(0.06f, 0.12f, 0.17f, 0.72f), true);
        image.rectTransform.anchoredPosition = anchoredPosition;

        Button button = image.gameObject.AddComponent<Button>();
        button.targetGraphic = image;
        button.transition = Selectable.Transition.ColorTint;
        ColorBlock colors = button.colors;
        colors.normalColor = new Color(1f, 1f, 1f, 0.82f);
        colors.highlightedColor = new Color(1f, 1f, 1f, 1f);
        colors.pressedColor = new Color(0.65f, 0.82f, 1f, 1f);
        colors.selectedColor = colors.highlightedColor;
        colors.disabledColor = new Color(1f, 1f, 1f, 0.35f);
        colors.colorMultiplier = 1f;
        colors.fadeDuration = 0.08f;
        button.colors = colors;
        button.onClick.AddListener(onClick);

        CreateLabel(objectName + " Label", image.transform, label, Vector2.zero, Vector2.one,
            new Vector2(0.5f, 0.5f), Vector2.zero, Vector2.zero, fontSize, Color.white);
        return image.gameObject;
    }

    private void CreateLabel(
        string objectName,
        Transform parent,
        string label,
        Vector2 anchorMin,
        Vector2 anchorMax,
        Vector2 pivot,
        Vector2 size,
        Vector2 anchoredPosition,
        int fontSize,
        Color color)
    {
        GameObject textObject = new GameObject(objectName, typeof(RectTransform), typeof(CanvasRenderer), typeof(Text));
        textObject.layer = 5;
        RectTransform rect = textObject.GetComponent<RectTransform>();
        rect.SetParent(parent, false);
        rect.anchorMin = anchorMin;
        rect.anchorMax = anchorMax;
        rect.pivot = pivot;
        rect.sizeDelta = size;
        rect.anchoredPosition = anchoredPosition;

        Text text = textObject.GetComponent<Text>();
        text.font = uiFont;
        text.text = label;
        text.fontSize = fontSize;
        text.fontStyle = FontStyle.Bold;
        text.color = color;
        text.alignment = TextAnchor.MiddleCenter;
        text.horizontalOverflow = HorizontalWrapMode.Wrap;
        text.verticalOverflow = VerticalWrapMode.Overflow;
        text.resizeTextForBestFit = true;
        text.resizeTextMinSize = Mathf.Max(12, fontSize - 5);
        text.resizeTextMaxSize = fontSize;
        text.raycastTarget = false;
    }

    private void AddPointerTrigger(GameObject target, EventTriggerType eventType, UnityAction<BaseEventData> callback)
    {
        EventTrigger trigger = target.GetComponent<EventTrigger>();
        if (trigger == null)
        {
            trigger = target.AddComponent<EventTrigger>();
            trigger.triggers = new System.Collections.Generic.List<EventTrigger.Entry>();
        }

        EventTrigger.Entry entry = new EventTrigger.Entry();
        entry.eventID = eventType;
        entry.callback = new EventTrigger.TriggerEvent();
        entry.callback.AddListener(callback);
        trigger.triggers.Add(entry);
    }

    private void OnJoystickPointerDown(BaseEventData eventData)
    {
        PointerEventData pointer = eventData as PointerEventData;
        if (pointer == null || (joystickPointerId != NoPointer && joystickPointerId != pointer.pointerId))
        {
            return;
        }

        joystickPointerId = pointer.pointerId;
        UpdateJoystick(pointer);
    }

    private void OnJoystickDrag(BaseEventData eventData)
    {
        PointerEventData pointer = eventData as PointerEventData;
        if (pointer != null && pointer.pointerId == joystickPointerId)
        {
            UpdateJoystick(pointer);
        }
    }

    private void OnJoystickPointerUp(BaseEventData eventData)
    {
        PointerEventData pointer = eventData as PointerEventData;
        if (pointer != null && pointer.pointerId == joystickPointerId)
        {
            ResetJoystick();
        }
    }

    private void UpdateJoystick(PointerEventData pointer)
    {
        Vector2 localPoint;
        if (!RectTransformUtility.ScreenPointToLocalPointInRectangle(
                joystickRect, pointer.position, pointer.pressEventCamera, out localPoint))
        {
            return;
        }

        float radius = Mathf.Min(joystickRect.rect.width, joystickRect.rect.height) * 0.37f;
        Vector2 clamped = Vector2.ClampMagnitude(localPoint, radius);
        joystickKnob.anchoredPosition = clamped;
        moveInput = radius > 0f ? clamped / radius : Vector2.zero;
        if (player != null)
        {
            player.SetMobileMoveInput(moveInput);
        }
    }

    private void OnLookPointerDown(BaseEventData eventData)
    {
        PointerEventData pointer = eventData as PointerEventData;
        if (pointer == null || (lookPointerId != NoPointer && lookPointerId != pointer.pointerId))
        {
            return;
        }

        lookPointerId = pointer.pointerId;
        lastLookPosition = pointer.position;
    }

    private void OnLookDrag(BaseEventData eventData)
    {
        PointerEventData pointer = eventData as PointerEventData;
        if (pointer == null || pointer.pointerId != lookPointerId)
        {
            return;
        }

        Vector2 delta = pointer.position - lastLookPosition;
        lastLookPosition = pointer.position;
        if (player != null)
        {
            player.AddTouchLookDelta(delta);
        }
    }

    private void OnLookPointerUp(BaseEventData eventData)
    {
        PointerEventData pointer = eventData as PointerEventData;
        if (pointer != null && pointer.pointerId == lookPointerId)
        {
            lookPointerId = NoPointer;
        }
    }

    private void ResetTouchInput()
    {
        joystickPointerId = NoPointer;
        lookPointerId = NoPointer;
        moveInput = Vector2.zero;
        if (joystickKnob != null)
        {
            joystickKnob.anchoredPosition = Vector2.zero;
        }
        if (player != null)
        {
            player.SetMobileMoveInput(Vector2.zero);
        }
    }

    private void ResetJoystick()
    {
        joystickPointerId = NoPointer;
        moveInput = Vector2.zero;
        if (joystickKnob != null)
        {
            joystickKnob.anchoredPosition = Vector2.zero;
        }
        if (player != null)
        {
            player.SetMobileMoveInput(Vector2.zero);
        }
    }

    private void OnJumpPressed()
    {
        if (player != null)
        {
            player.TryJump();
        }
    }

    private void OnAttackPressed()
    {
        if (equipManager != null)
        {
            equipManager.AttackFromTouch();
        }
    }

    private void OnInteractPressed()
    {
        if (interactionManager != null)
        {
            interactionManager.TryInteract();
        }
    }

    private void OnRotatePressed()
    {
        if (equipManager != null)
        {
            equipManager.RotateBuildingFromTouch();
        }
    }

    private void OnBuildPressed()
    {
        if (equipManager != null)
        {
            equipManager.AltAttackFromTouch();
        }
    }

    private void OnInventoryPressed()
    {
        if (inventory != null)
        {
            inventory.Toggle();
        }
    }

    private void TogglePause()
    {
        if (isPaused)
        {
            ResumeGame();
        }
        else
        {
            PauseGame();
        }
    }

    private void PauseGame()
    {
        if (inventory != null && inventory.isOpen())
        {
            inventory.Toggle();
        }
        if (craftingWindow != null && craftingWindow.gameObject.activeInHierarchy)
        {
            craftingWindow.gameObject.SetActive(false);
        }
        if (buildingWindow != null && buildingWindow.gameObject.activeInHierarchy)
        {
            buildingWindow.gameObject.SetActive(false);
        }

        isPaused = true;
        Time.timeScale = 0f;
        if (player != null)
        {
            player.ToggleCursor(true);
        }
        ResetTouchInput();
        RefreshControls();
    }

    private void ResumeGame()
    {
        isPaused = false;
        Time.timeScale = 1f;
        if (player != null)
        {
            player.ToggleCursor(false);
        }
        RefreshControls();
    }

    private void ReturnToMenu()
    {
        isPaused = false;
        Time.timeScale = 1f;
        SceneManager.LoadScene("Menu");
    }

    private static void SetActiveIfChanged(GameObject target, bool active)
    {
        if (target != null && target.activeSelf != active)
        {
            target.SetActive(active);
        }
    }
}
