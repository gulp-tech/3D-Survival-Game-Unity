using UnityEngine;
using UnityEngine.UI;

/// <summary>
/// Runtime loadout panel for the existing menu scene. It provides a five-suit selector
/// and simple same-network host/join controls without requiring scene prefab wiring.
/// </summary>
public sealed class AstronautLoadoutMenu : MonoBehaviour
{
    private Canvas canvas;
    private Menu menu;
    private InputField playerNameInput;
    private InputField hostAddressInput;
    private AstronautAppearance previewAppearance;
    private Transform previewRoot;
    private Camera previewCamera;
    private RenderTexture previewTexture;
    private Text messageText;
    private Text previewCallsignText;
    private Button[] skinButtons;
    private Text[] skinLabels;
    private bool initialized;
    private Font uiFont;
    private Sprite whiteSprite;

    public void Initialize(Canvas ownerCanvas, Menu ownerMenu)
    {
        if (initialized || ownerCanvas == null || ownerMenu == null)
            return;

        canvas = ownerCanvas;
        menu = ownerMenu;
        initialized = true;
        uiFont = Resources.GetBuiltinResource<Font>("Arial.ttf");
        if (uiFont == null)
            uiFont = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
        whiteSprite = Sprite.Create(Texture2D.whiteTexture, new Rect(0f, 0f, 1f, 1f), new Vector2(0.5f, 0.5f));
        BuildPanel();
    }

    private void Update()
    {
        if (previewRoot != null)
            previewRoot.Rotate(Vector3.up, 14f * Time.unscaledDeltaTime, Space.Self);
    }

    private void BuildPanel()
    {
        GameObject panel = new GameObject("Astronaut loadout and LAN", typeof(RectTransform), typeof(Image));
        panel.transform.SetParent(canvas.transform, false);
        RectTransform panelRect = panel.GetComponent<RectTransform>();
        panelRect.anchorMin = new Vector2(1f, 0.5f);
        panelRect.anchorMax = new Vector2(1f, 0.5f);
        panelRect.pivot = new Vector2(1f, 0.5f);
        panelRect.anchoredPosition = new Vector2(-28f, 0f);
        panelRect.sizeDelta = new Vector2(465f, 670f);
        Image panelImage = panel.GetComponent<Image>();
        panelImage.sprite = whiteSprite;
        panelImage.color = new Color(0.025f, 0.055f, 0.075f, 0.94f);
        panelImage.raycastTarget = true;

        AddText(panel.transform, "ЭКИПИРОВКА КОСМОНАВТА", new Vector2(0f, -24f), new Vector2(425f, 38f),
            25, FontStyle.Bold, TextAnchor.MiddleLeft, new Color(0.87f, 0.97f, 1f, 1f));
        AddText(panel.transform, "КОСМИЧЕСКИЙ КОСТЮМ  /  5 ВАРИАНТОВ", new Vector2(0f, -63f),
            new Vector2(425f, 24f), 13, FontStyle.Bold, TextAnchor.MiddleLeft, new Color(0.33f, 0.79f, 0.82f, 1f));
        BuildPreview(panel.transform);

        skinButtons = new Button[AstronautSkinCatalog.SkinCount];
        skinLabels = new Text[AstronautSkinCatalog.SkinCount];
        for (int i = 0; i < AstronautSkinCatalog.SkinCount; i++)
        {
            int skinIndex = i;
            float y = -103f - i * 45f;
            Button button = CreateButton(panel.transform, "Suit " + (i + 1), new Vector2(-76f, y),
                new Vector2(268f, 40f), new Color(0.06f, 0.10f, 0.13f, 0.98f));
            button.onClick.AddListener(() => SelectSkin(skinIndex));
            skinButtons[i] = button;

            AstronautSkinCatalog.SkinData skin = AstronautSkinCatalog.Get(i);
            Image swatch = CreateImage(button.transform, "Suit color", new Vector2(-100f, 0f), new Vector2(22f, 22f), skin.Accent);
            swatch.raycastTarget = false;
            CenterRect(swatch.rectTransform, new Vector2(-100f, 0f), new Vector2(22f, 22f));
            Text label = AddText(button.transform, string.Empty, Vector2.zero, new Vector2(200f, 36f),
                15, FontStyle.Bold, TextAnchor.MiddleLeft, new Color(0.89f, 0.94f, 0.96f, 1f));
            CenterRect(label.rectTransform, new Vector2(20f, 0f), new Vector2(200f, 36f));
            skinLabels[i] = label;
        }
        RefreshSkinButtons();

        AddText(panel.transform, "Костюм отображается от первого лица на руках,\nа в сети — целиком вместе с визором и рюкзаком.",
            new Vector2(0f, -345f), new Vector2(425f, 40f), 13, FontStyle.Normal,
            TextAnchor.MiddleLeft, new Color(0.62f, 0.72f, 0.77f, 1f));
        CreateImage(panel.transform, "Divider", new Vector2(0f, -375f), new Vector2(425f, 1f), new Color(0.22f, 0.36f, 0.41f, 0.9f));

        AddText(panel.transform, "СОВМЕСТНАЯ ИГРА  /  ЛОКАЛЬНАЯ СЕТЬ", new Vector2(0f, -397f),
            new Vector2(425f, 26f), 14, FontStyle.Bold, TextAnchor.MiddleLeft, new Color(0.87f, 0.97f, 1f, 1f));
        playerNameInput = CreateInputField(panel.transform, "Pilot name", new Vector2(0f, -423f),
            new Vector2(425f, 38f), "Имя космонавта", "Космонавт");

        Button hostButton = CreateButton(panel.transform, "Host LAN session", new Vector2(0f, -469f),
            new Vector2(425f, 42f), new Color(0.08f, 0.40f, 0.43f, 1f));
        Text hostLabel = AddText(hostButton.transform, "СОЗДАТЬ КОМНАТУ  ·  ХОСТ", Vector2.zero, new Vector2(405f, 36f),
            15, FontStyle.Bold, TextAnchor.MiddleCenter, Color.white);
        CenterRect(hostLabel.rectTransform, Vector2.zero, new Vector2(405f, 36f));
        hostButton.onClick.AddListener(() => menu.StartLanHost(playerNameInput != null ? playerNameInput.text : ""));

        hostAddressInput = CreateInputField(panel.transform, "Host address", new Vector2(0f, -516f),
            new Vector2(425f, 38f), "IP-адрес хоста, например 192.168.1.10", "");
        Button joinButton = CreateButton(panel.transform, "Join LAN session", new Vector2(0f, -562f),
            new Vector2(425f, 42f), new Color(0.13f, 0.22f, 0.34f, 1f));
        Text joinLabel = AddText(joinButton.transform, "ПОДКЛЮЧИТЬСЯ К ХОСТУ", Vector2.zero, new Vector2(405f, 36f),
            15, FontStyle.Bold, TextAnchor.MiddleCenter, Color.white);
        CenterRect(joinLabel.rectTransform, Vector2.zero, new Vector2(405f, 36f));
        joinButton.onClick.AddListener(() => menu.JoinLanGame(
            hostAddressInput != null ? hostAddressInput.text : "",
            playerNameInput != null ? playerNameInput.text : ""));

        messageText = AddText(panel.transform,
            "Хост и остальные игроки должны быть в одной сети Wi-Fi / LAN. Порт: 27931.",
            new Vector2(0f, -626f), new Vector2(425f, 44f), 12, FontStyle.Normal,
            TextAnchor.MiddleLeft, new Color(0.58f, 0.71f, 0.77f, 1f));
    }

    private void BuildPreview(Transform panel)
    {
        Image frame = CreateImage(panel, "Suit preview frame", new Vector2(130f, -186f),
            new Vector2(130f, 186f), new Color(0.055f, 0.095f, 0.12f, 1f));
        frame.raycastTarget = false;

        previewTexture = new RenderTexture(256, 384, 16, RenderTextureFormat.ARGB32);
        previewTexture.name = "Astronaut skin preview";
        previewTexture.antiAliasing = 1;
        previewTexture.filterMode = FilterMode.Bilinear;
        previewTexture.wrapMode = TextureWrapMode.Clamp;
        previewTexture.Create();

        GameObject previewImageObject = new GameObject("Live 3D suit preview", typeof(RectTransform), typeof(RawImage));
        previewImageObject.transform.SetParent(frame.transform, false);
        RectTransform imageRect = previewImageObject.GetComponent<RectTransform>();
        imageRect.anchorMin = Vector2.zero;
        imageRect.anchorMax = Vector2.one;
        imageRect.offsetMin = new Vector2(3f, 3f);
        imageRect.offsetMax = new Vector2(-3f, -3f);
        RawImage rawImage = previewImageObject.GetComponent<RawImage>();
        rawImage.texture = previewTexture;
        rawImage.color = Color.white;
        rawImage.raycastTarget = false;

        previewRoot = new GameObject("Astronaut skin preview model").transform;
        previewRoot.gameObject.layer = 30;
        previewAppearance = previewRoot.gameObject.AddComponent<AstronautAppearance>();
        previewAppearance.ConfigurePreview(AstronautSkinCatalog.SelectedIndex);

        GameObject cameraObject = new GameObject("Astronaut skin preview camera");
        cameraObject.layer = 30;
        previewCamera = cameraObject.AddComponent<Camera>();
        previewCamera.enabled = true;
        previewCamera.clearFlags = CameraClearFlags.SolidColor;
        previewCamera.backgroundColor = new Color(0.025f, 0.055f, 0.075f, 1f);
        previewCamera.cullingMask = 1 << 30;
        previewCamera.targetTexture = previewTexture;
        previewCamera.fieldOfView = 34f;
        previewCamera.nearClipPlane = 0.1f;
        previewCamera.farClipPlane = 20f;
        previewCamera.allowHDR = false;
        previewCamera.allowMSAA = false;
        Vector3 cameraPosition = new Vector3(0.18f, 1.03f, 3.2f);
        cameraObject.transform.position = cameraPosition;
        cameraObject.transform.rotation = Quaternion.LookRotation(new Vector3(0f, 0.98f, 0f) - cameraPosition, Vector3.up);

        AddText(panel, "ПРЕДПОЛЁТНЫЙ ВИД", new Vector2(130f, -294f), new Vector2(140f, 18f),
            11, FontStyle.Bold, TextAnchor.MiddleCenter, new Color(0.42f, 0.82f, 0.84f, 1f));
        previewCallsignText = AddText(panel, AstronautSkinCatalog.Get(AstronautSkinCatalog.SelectedIndex).Callsign,
            new Vector2(130f, -315f), new Vector2(140f, 18f), 11, FontStyle.Normal,
            TextAnchor.MiddleCenter, new Color(0.65f, 0.76f, 0.80f, 1f));
    }

    public void ShowMessage(string message, bool isError)
    {
        if (messageText == null)
            return;
        messageText.text = message ?? string.Empty;
        messageText.color = isError ? new Color(1f, 0.55f, 0.43f, 1f) : new Color(0.58f, 0.84f, 0.83f, 1f);
    }

    private void SelectSkin(int index)
    {
        AstronautSkinCatalog.Select(index);
        if (previewAppearance != null)
            previewAppearance.SetSkin(index);
        if (previewCallsignText != null)
            previewCallsignText.text = AstronautSkinCatalog.Get(index).Callsign;
        RefreshSkinButtons();
    }

    private void RefreshSkinButtons()
    {
        if (skinButtons == null || skinLabels == null)
            return;

        int selected = AstronautSkinCatalog.SelectedIndex;
        for (int i = 0; i < skinButtons.Length; i++)
        {
            AstronautSkinCatalog.SkinData skin = AstronautSkinCatalog.Get(i);
            bool isSelected = i == selected;
            Image background = skinButtons[i].GetComponent<Image>();
            if (background != null)
                background.color = isSelected ? new Color(0.08f, 0.23f, 0.27f, 1f) : new Color(0.06f, 0.10f, 0.13f, 0.98f);
            skinLabels[i].text = (isSelected ? "✓  " : "    ") + (i + 1).ToString("00") + "   " + skin.Name;
            skinLabels[i].color = isSelected ? Color.white : new Color(0.78f, 0.86f, 0.89f, 1f);
        }
    }

    private static void CenterRect(RectTransform rect, Vector2 position, Vector2 size)
    {
        rect.anchorMin = rect.anchorMax = new Vector2(0.5f, 0.5f);
        rect.pivot = new Vector2(0.5f, 0.5f);
        rect.anchoredPosition = position;
        rect.sizeDelta = size;
    }

    private Button CreateButton(Transform parent, string objectName, Vector2 position, Vector2 size, Color color)
    {
        GameObject buttonObject = new GameObject(objectName, typeof(RectTransform), typeof(Image), typeof(Button));
        buttonObject.transform.SetParent(parent, false);
        RectTransform rect = buttonObject.GetComponent<RectTransform>();
        rect.anchorMin = rect.anchorMax = new Vector2(0.5f, 1f);
        rect.pivot = new Vector2(0.5f, 1f);
        rect.anchoredPosition = position;
        rect.sizeDelta = size;
        Image image = buttonObject.GetComponent<Image>();
        image.sprite = whiteSprite;
        image.color = color;
        Button button = buttonObject.GetComponent<Button>();
        button.targetGraphic = image;
        ColorBlock colors = button.colors;
        colors.normalColor = Color.white;
        colors.highlightedColor = new Color(0.82f, 0.96f, 1f, 1f);
        colors.pressedColor = new Color(0.65f, 0.88f, 0.92f, 1f);
        colors.selectedColor = Color.white;
        colors.disabledColor = new Color(0.45f, 0.49f, 0.52f, 0.6f);
        button.colors = colors;
        return button;
    }

    private Image CreateImage(Transform parent, string objectName, Vector2 position, Vector2 size, Color color)
    {
        GameObject imageObject = new GameObject(objectName, typeof(RectTransform), typeof(Image));
        imageObject.transform.SetParent(parent, false);
        RectTransform rect = imageObject.GetComponent<RectTransform>();
        rect.anchorMin = rect.anchorMax = new Vector2(0.5f, 1f);
        rect.pivot = new Vector2(0.5f, 0.5f);
        rect.anchoredPosition = position;
        rect.sizeDelta = size;
        Image image = imageObject.GetComponent<Image>();
        image.sprite = whiteSprite;
        image.color = color;
        return image;
    }

    private Text AddText(Transform parent, string value, Vector2 position, Vector2 size, int fontSize,
        FontStyle style, TextAnchor alignment, Color color)
    {
        GameObject textObject = new GameObject("Text", typeof(RectTransform), typeof(Text));
        textObject.transform.SetParent(parent, false);
        RectTransform rect = textObject.GetComponent<RectTransform>();
        rect.anchorMin = rect.anchorMax = new Vector2(0.5f, 1f);
        rect.pivot = new Vector2(0.5f, 0.5f);
        rect.anchoredPosition = position;
        rect.sizeDelta = size;
        Text text = textObject.GetComponent<Text>();
        text.text = value;
        if (uiFont != null)
            text.font = uiFont;
        text.fontSize = fontSize;
        text.fontStyle = style;
        text.alignment = alignment;
        text.color = color;
        text.horizontalOverflow = HorizontalWrapMode.Wrap;
        text.verticalOverflow = VerticalWrapMode.Overflow;
        text.raycastTarget = false;
        return text;
    }

    private void OnDestroy()
    {
        if (previewCamera != null)
        {
            previewCamera.targetTexture = null;
            Destroy(previewCamera.gameObject);
        }
        if (previewRoot != null)
            Destroy(previewRoot.gameObject);
        if (previewTexture != null)
        {
            previewTexture.Release();
            Destroy(previewTexture);
        }
        if (whiteSprite != null)
            Destroy(whiteSprite);
    }

    private InputField CreateInputField(Transform parent, string objectName, Vector2 position,
        Vector2 size, string placeholder, string initialValue)
    {
        GameObject fieldObject = new GameObject(objectName, typeof(RectTransform), typeof(Image), typeof(InputField));
        fieldObject.transform.SetParent(parent, false);
        RectTransform rect = fieldObject.GetComponent<RectTransform>();
        rect.anchorMin = rect.anchorMax = new Vector2(0.5f, 1f);
        rect.pivot = new Vector2(0.5f, 1f);
        rect.anchoredPosition = position;
        rect.sizeDelta = size;
        Image background = fieldObject.GetComponent<Image>();
        background.sprite = whiteSprite;
        background.color = new Color(0.07f, 0.11f, 0.14f, 1f);

        Text valueText = AddText(fieldObject.transform, initialValue, new Vector2(0f, 0f),
            new Vector2(size.x - 22f, size.y - 4f), 14, FontStyle.Normal, TextAnchor.MiddleLeft,
            new Color(0.91f, 0.96f, 0.97f, 1f));
        Text placeholderText = AddText(fieldObject.transform, placeholder, new Vector2(0f, 0f),
            new Vector2(size.x - 22f, size.y - 4f), 13, FontStyle.Italic, TextAnchor.MiddleLeft,
            new Color(0.47f, 0.59f, 0.64f, 1f));

        // InputField expects text and placeholder to stretch inside the field rather than use
        // the top-centered anchors used by the panel's static labels.
        RectTransform valueRect = valueText.rectTransform;
        valueRect.anchorMin = Vector2.zero;
        valueRect.anchorMax = Vector2.one;
        valueRect.pivot = new Vector2(0.5f, 0.5f);
        valueRect.anchoredPosition = new Vector2(0f, 0f);
        valueRect.sizeDelta = new Vector2(-22f, -4f);
        RectTransform placeholderRect = placeholderText.rectTransform;
        placeholderRect.anchorMin = Vector2.zero;
        placeholderRect.anchorMax = Vector2.one;
        placeholderRect.pivot = new Vector2(0.5f, 0.5f);
        placeholderRect.anchoredPosition = Vector2.zero;
        placeholderRect.sizeDelta = new Vector2(-22f, -4f);

        InputField input = fieldObject.GetComponent<InputField>();
        input.textComponent = valueText;
        input.placeholder = placeholderText;
        input.text = initialValue;
        input.characterLimit = 40;
        input.lineType = InputField.LineType.SingleLine;
        input.targetGraphic = background;
        return input;
    }
}
