using System;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

/// <summary>
/// Round touch button. Fires <see cref="onPressed"/> on pointer down
/// (not on release) so attacks/jumps feel instant on mobile.
/// </summary>
public class MobileButton : MonoBehaviour, IPointerDownHandler
{
    public string label = "BTN";
    public Color color = new Color(0.15f, 0.15f, 0.15f, 0.55f);
    public Action onPressed;

    public void OnPointerDown(PointerEventData eventData)
    {
        onPressed?.Invoke();
    }

    /// <summary>Builds a circular button with a text label. Called by MobileControlsUI.</summary>
    public static MobileButton Create(string label, Vector2 size, Color color, Action onPressed)
    {
        var go = new GameObject(label + "Button");
        var rt = go.AddComponent<RectTransform>();
        rt.sizeDelta = size;

        var img = go.AddComponent<Image>();
        img.color = color;
        // Circular sprite generated at runtime (no assets needed)
        img.sprite = MakeCircleSprite(128);
        img.preserveAspect = true;

        var btn = go.AddComponent<MobileButton>();
        btn.label = label;
        btn.color = color;
        btn.onPressed = onPressed;

        var txtGo = new GameObject("Label");
        var txtRt = txtGo.AddComponent<RectTransform>();
        txtRt.anchorMin = Vector2.zero;
        txtRt.anchorMax = Vector2.one;
        txtRt.offsetMin = Vector2.zero;
        txtRt.offsetMax = Vector2.zero;
        txtGo.transform.SetParent(go.transform, false);

        var txt = txtGo.AddComponent<Text>();
        txt.text = label;
        txt.alignment = TextAnchor.MiddleCenter;
        txt.fontSize = 22;
        txt.color = Color.white;
        txt.font = Resources.GetBuiltinResource<Font>("Arial.ttf");

        return btn;
    }

    static Sprite MakeCircleSprite(int size)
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
                // soft edge
                if (d > radius - 4f) a = Mathf.Clamp01((radius - d) / 4f);
                tex.SetPixel(x, y, new Color(1f, 1f, 1f, a));
            }
        }
        tex.Apply();
        return Sprite.Create(tex, new Rect(0, 0, size, size), new Vector2(0.5f, 0.5f));
    }
}
