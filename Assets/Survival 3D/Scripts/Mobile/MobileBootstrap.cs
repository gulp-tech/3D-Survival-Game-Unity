using UnityEngine;
using UnityEngine.SceneManagement;

/// <summary>
/// Auto-installs mobile support into the Game scene at runtime.
/// Responsibilities:
///  - landscape orientation + fullscreen on mobile
///  - target frame rate / quality scaling for battery &amp; thermals
///  - creates MobileInputManager + MobileControlsUI if missing
///  - disables desktop cursor-lock behaviour on touch devices
///
/// A [RuntimeInitializeOnLoadMethod] hook installs everything on scene
/// load (and re-installs on every Game scene load, e.g. after dying and
/// starting a new game), so you do NOT need to edit Game.unity — but you
/// can also drop this component on any GameObject for clarity.
/// </summary>
public class MobileBootstrap : MonoBehaviour
{
    [Header("Mobile")]
    public bool forceLandscape = true;
    public int targetFrameRate = 60;
    public bool applyPerformanceScaling = true;

    void Awake()
    {
        Init(forceLandscape, targetFrameRate, applyPerformanceScaling);
        EnsureInstalled();
    }

    public static void Init(bool forceLandscape = true, int targetFrameRate = 60, bool applyPerformance = true)
    {
        if (!MobileInputManager.IsMobilePlatform)
            return;

        if (forceLandscape)
        {
            Screen.orientation = UIOrientation.LandscapeLeft;
            Screen.fullScreen = true;
        }
        Application.targetFrameRate = targetFrameRate;
        QualitySettings.vSyncCount = 0; // frame rate is capped explicitly

        if (applyPerformance)
            MobilePerformance.Apply();
    }

    /// <summary>Creates the mobile objects if they are not already in the scene.</summary>
    public static void EnsureInstalled()
    {
        if (FindObjectOfType<MobileInputManager>() == null)
        {
            var go = new GameObject("MobileInputManager");
            go.AddComponent<MobileInputManager>();
        }
        if (FindObjectOfType<MobileControlsUI>() == null)
        {
            var go = new GameObject("MobileControlsUI");
            go.AddComponent<MobileControlsUI>();
        }
    }

    // Install automatically when the Game scene loads, so no manual
    // scene editing is required for the port to work.
    [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
    static void AutoInstall()
    {
        if (SceneManager.GetActiveScene().name == "Game")
        {
            Init();
            EnsureInstalled();
        }
        SceneManager.sceneLoaded += OnSceneLoaded;
    }

    static void OnSceneLoaded(Scene scene, LoadSceneMode mode)
    {
        // Re-install on each Game scene entry (e.g. after death -> Menu -> New Game)
        if (scene.name == "Game")
        {
            Init();
            EnsureInstalled();
        }
    }
}
