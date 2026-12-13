using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.UI;
using UnityEngine.SceneManagement;
public class Menu : MonoBehaviour
{
    
    public RawImage FadeScreenStarting;
    public Canvas FadeScreenCanvas;
    public GameObject instructionimage;
    public void OnNewGameButton()
    {
        LanMultiplayerSession.PrepareSolo();
        FadeScreenCanvas.GetComponent<Canvas>().sortingOrder = 2;
        SceneManager.LoadScene("Game");
        FadeScreenStarting.GetComponent<Animation>().Play("sleep_anim");
    }

    public void StartLanHost(string playerName)
    {
        LanMultiplayerSession.PrepareHost(playerName);
        SceneManager.LoadScene("Game");
    }

    public void JoinLanGame(string hostAddress, string playerName)
    {
        string address = (hostAddress ?? string.Empty).Trim();
        if (address.Length == 0 || address.Length > 80)
        {
            AstronautLoadoutMenu panel = GetComponent<AstronautLoadoutMenu>();
            if (panel != null)
                panel.ShowMessage("Укажи IPv4-адрес хоста в локальной сети.", true);
            return;
        }

        LanMultiplayerSession.PrepareClient(address, playerName);
        SceneManager.LoadScene("Game");
    }

    
    public void OnInstructionButton()
    {
        instructionimage.SetActive(true);
    }

    public void OutInstructionButton()
    {
        instructionimage.SetActive(false);
    }
    
    public void OnQuitButton()
    {
        Application.Quit();
    }
    
    // Start is called before the first frame update
    void Start()
    {
        if (Application.isMobilePlatform)
        {
            Screen.orientation = ScreenOrientation.LandscapeRight;
            CanvasScaler[] canvasScalers = FindObjectsOfType<CanvasScaler>();
            for (int i = 0; i < canvasScalers.Length; i++)
            {
                if (canvasScalers[i].uiScaleMode == CanvasScaler.ScaleMode.ScaleWithScreenSize)
                    canvasScalers[i].matchWidthOrHeight = 1f;
            }
        }

        AstronautLoadoutMenu loadoutPanel = GetComponent<AstronautLoadoutMenu>();
        if (loadoutPanel == null)
            loadoutPanel = gameObject.AddComponent<AstronautLoadoutMenu>();
        loadoutPanel.Initialize(GetComponent<Canvas>(), this);
    }

    // Update is called once per frame
    void Update()
    {
        
    }
}
