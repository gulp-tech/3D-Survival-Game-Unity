using UnityEngine;

/// <summary>
/// Runtime performance scaling for phones. Picks a QualitySettings level
/// based on device RAM / CPU and caps the frame rate to save battery.
/// The project ships three URP quality levels (Medium / High / Ultra);
/// on mobile we force Medium (index 0) on low-end devices and allow
/// High on powerful ones. Ultra is never used on handhelds.
/// </summary>
public static class MobilePerformance
{
    public static void Apply()
    {
        if (!MobileInputManager.IsMobilePlatform)
            return;

        long ramMB = SystemInfo.systemMemorySize; // MB
        int cores = SystemInfo.processorCount;

        int level;
        if (ramMB >= 6000 && cores >= 8)
            level = 1;          // High — flagship phones
        else
            level = 0;          // Medium — everything else

        if (QualitySettings.names.Length > level)
            QualitySettings.SetQualityLevel(level, true);

        // Battery-friendly caps
        Application.targetFrameRate = (level == 1) ? 60 : 30;
        QualitySettings.vSyncCount = 0;
        QualitySettings.antiAliasing = 0; // MSAA is very expensive on mobile GPUs
        QualitySettings.shadowDistance = (level == 1) ? 25f : 15f;
        QualitySettings.pixelLightCount = 1;

        Debug.Log($"[MobilePerformance] RAM={ramMB}MB cores={cores} -> quality '{QualitySettings.GetQualityLevel()}' " +
                  $"({QualitySettings.names[QualitySettings.GetQualityLevel()]}) @ {Application.targetFrameRate}fps");
    }
}
