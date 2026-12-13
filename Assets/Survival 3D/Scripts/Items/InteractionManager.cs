using System;
using System.Collections;
using System.Collections.Generic;
using TMPro;
using UnityEngine;
using UnityEngine.InputSystem;


public class InteractionManager : MonoBehaviour
{
    public float checkRate = 0.05f;
    private float lastCheckTime;
    public float maxCheckDistance;
    public LayerMask layerMask;

    private GameObject currentInteractGameObject;
    private IInteractable currentInteractable;

    public TextMeshProUGUI prompttext;
    private Camera cam;

    private void Start()
    {
        cam = Camera.main;
    }

    private void Update()
    {
        if (Time.time - lastCheckTime <= checkRate)
            return;

        lastCheckTime = Time.time;
        Ray ray = cam.ScreenPointToRay(new Vector3(Screen.width / 2, Screen.height / 2, 0));
        RaycastHit hit;
        IInteractable nextInteractable = null;
        GameObject nextGameObject = null;

        if (Physics.Raycast(ray, out hit, maxCheckDistance, layerMask))
        {
            nextInteractable = hit.collider.GetComponent<IInteractable>();
            if (nextInteractable != null)
                nextGameObject = hit.collider.gameObject;
        }

        if (nextGameObject != currentInteractGameObject || nextInteractable != currentInteractable)
        {
            currentInteractGameObject = nextGameObject;
            currentInteractable = nextInteractable;
            if (currentInteractable != null)
                SetPromptText();
            else
                prompttext.gameObject.SetActive(false);
        }
    }

    public bool HasInteractable
    {
        get { return currentInteractable != null; }
    }

    //called when we hover over a new interactable
    void SetPromptText()
    {
        prompttext.gameObject.SetActive(true);
        string inputHint = Application.isMobilePlatform ? "<b>[USE]</b>" : "<b>[E]</b>";
        prompttext.text = string.Format("{0} {1}", inputHint, currentInteractable.GetInteractPrompt());
    }

    public void OnInteractInput(InputAction.CallbackContext context)
    {
        if (context.phase == InputActionPhase.Started)
            TryInteract();
    }

    public void TryInteract()
    {
        if (currentInteractable == null)
            return;

        IInteractable target = currentInteractable;
        currentInteractGameObject = null;
        currentInteractable = null;
        prompttext.gameObject.SetActive(false);
        target.OnInteract();
    }
    
}

public interface IInteractable
{
    
    // Farenizi bir öğenin üzerine getirdiğimizde görüntülenen özel bir etkileşim mesajı alan dize işlevi
    string GetInteractPrompt();
    
    // Nesneyle etkileşim kurulduğunda.. ("E")
    void OnInteract();
}