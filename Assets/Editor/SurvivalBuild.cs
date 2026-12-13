#if UNITY_EDITOR
using UnityEditor;
using UnityEditor.Build.Reporting;

/// <summary>
/// Headless Android build entry point used by build_android.bat / .sh.
/// Invoked via: Unity -batchmode -quit -executeMethod SurvivalBuild.BuildAndroid
/// Requires Unity 2020.3.35f1 with "Android Build Support" installed.
/// </summary>
public class SurvivalBuild
{
    public static void BuildAndroid()
    {
        // Mobile-friendly player settings (safe to set; CI/local both benefit)
        PlayerSettings.Android.targetArchitectures =
            AndroidArchitecture.ARMv7 | AndroidArchitecture.ARM64;
        PlayerSettings.SetScriptingBackend(
            BuildTargetGroup.Android, ScriptingImplementation.IL2CPP);

        // Use the scenes configured in EditorBuildSettings (Menu + Game)
        var scenes = EditorBuildSettings.scenes;
        string[] scenePaths = new string[scenes.Length];
        for (int i = 0; i < scenes.Length; i++)
            scenePaths[i] = scenes[i].path;

        BuildPlayerOptions options = new BuildPlayerOptions
        {
            scenes = scenePaths,
            locationPathName = "Build/Android/3D-Survival-Game.apk",
            target = BuildTarget.Android,
            options = BuildOptions.None
        };

        BuildReport report = BuildPipeline.BuildPlayer(options);
        BuildSummary summary = report.summary;

        if (summary.result == BuildResult.Succeeded)
        {
            UnityEngine.Debug.Log("BUILD SUCCEEDED -> " + summary.outputPath);
        }
        else
        {
            UnityEngine.Debug.LogError("BUILD FAILED -> " + summary.result);
            EditorApplication.Exit(1);
        }
    }
}
#endif
