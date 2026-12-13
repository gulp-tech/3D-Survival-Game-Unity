using UnityEngine;

/// <summary>
/// The five selectable expedition suit palettes. Keeping selection in PlayerPrefs means
/// the same suit is used by the local player and announced to LAN peers when joining.
/// </summary>
public static class AstronautSkinCatalog
{
    public const int SkinCount = 5;
    public const string PreferenceKey = "survival.astronaut.skin";

    public struct SkinData
    {
        public readonly string Name;
        public readonly string Callsign;
        public readonly Color Suit;
        public readonly Color Accent;
        public readonly Color Secondary;
        public readonly Color Dark;
        public readonly Color Visor;
        public readonly Color Glow;

        public SkinData(string name, string callsign, Color suit, Color accent, Color secondary,
            Color dark, Color visor, Color glow)
        {
            Name = name;
            Callsign = callsign;
            Suit = suit;
            Accent = accent;
            Secondary = secondary;
            Dark = dark;
            Visor = visor;
            Glow = glow;
        }
    }

    private static readonly SkinData[] Skins =
    {
        new SkinData("АРКТИКА", "01 / POLAR", new Color32(239, 244, 241, 255), new Color32(41, 195, 205, 255),
            new Color32(178, 211, 217, 255), new Color32(42, 59, 70, 255), new Color32(16, 44, 61, 255), new Color32(108, 245, 238, 255)),
        new SkinData("МАРС", "02 / RED", new Color32(238, 229, 215, 255), new Color32(218, 91, 52, 255),
            new Color32(184, 145, 121, 255), new Color32(55, 52, 53, 255), new Color32(27, 45, 61, 255), new Color32(255, 176, 91, 255)),
        new SkinData("АУРОРА", "03 / AURORA", new Color32(231, 237, 238, 255), new Color32(130, 105, 220, 255),
            new Color32(113, 192, 184, 255), new Color32(40, 47, 69, 255), new Color32(17, 37, 65, 255), new Color32(150, 255, 217, 255)),
        new SkinData("ЭКЛИПС", "04 / ECLIPSE", new Color32(171, 184, 190, 255), new Color32(247, 174, 57, 255),
            new Color32(110, 128, 139, 255), new Color32(30, 39, 50, 255), new Color32(11, 28, 46, 255), new Color32(255, 211, 91, 255)),
        new SkinData("СОЛЯРИС", "05 / SOLAR", new Color32(243, 237, 217, 255), new Color32(217, 167, 67, 255),
            new Color32(197, 181, 138, 255), new Color32(57, 57, 53, 255), new Color32(27, 41, 57, 255), new Color32(255, 229, 127, 255))
    };

    public static int SelectedIndex
    {
        get { return Mathf.Clamp(PlayerPrefs.GetInt(PreferenceKey, 0), 0, SkinCount - 1); }
    }

    public static SkinData Get(int index)
    {
        return Skins[Mathf.Clamp(index, 0, SkinCount - 1)];
    }

    public static void Select(int index)
    {
        PlayerPrefs.SetInt(PreferenceKey, Mathf.Clamp(index, 0, SkinCount - 1));
        PlayerPrefs.Save();
    }
}
