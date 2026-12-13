using System;
using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.InputSystem;


public class PlayerController : MonoBehaviour
{
    [Header("Movement")] public float moveSpeed;
    private Vector2 currentMovementInput;
    public float jumpForce;
    public LayerMask groundLayerMask;

    [Header("Look")] public Transform cameraContainer;
    public float minXLook;
    public float maxXLook;
    private float camCurXRot;
    public float lookSensitivity;

    private Vector2 mouseDelta;

    [HideInInspector]
    public bool canLook=true;

    void Start()
    {
        // No cursor to lock on touch devices
        if (!MobileInputManager.IsMobilePlatform)
            Cursor.lockState = CursorLockMode.Locked;
    }
    // Start is called before the first frame update

    //components

    private Rigidbody rig;
    public static PlayerController instance;
    private void Awake()
    {
        rig = GetComponent<Rigidbody>();

        instance = this;
    }


    
    //fixeduptade kullanmamın sebebi 0.02 saniyede çalışıp her framede çalışmayarak fiziğin daha iyi çalışmasını sağlamak
    void FixedUpdate()
    {
        Move();
    }

    private void LateUpdate()
    {
        if (canLook == true)
        {
            CameraLook();
        }
        
    }

    private void Move()
    {
        // Keyboard/gamepad (Input System) + virtual joystick (mobile) combined
        Vector2 move = currentMovementInput;
        if (MobileInputManager.instance != null && MobileInputManager.instance.MoveVector.sqrMagnitude > 0.01f)
            move = MobileInputManager.instance.MoveVector;

        Vector3 dir = transform.forward * move.y + transform.right * move.x;
        dir *= moveSpeed;
        dir.y = rig.velocity.y;

        rig.velocity = dir;

    }

    private void CameraLook()
    {
        // Mouse/gamepad look + touch-drag look combined
        Vector2 look = mouseDelta;
        if (MobileInputManager.instance != null)
            look += MobileInputManager.instance.ConsumeLookDelta();

        //look up
        camCurXRot += look.y * lookSensitivity;
        //clamp the max and min look
        camCurXRot = Mathf.Clamp(camCurXRot, minXLook, maxXLook);
        cameraContainer.localEulerAngles = new Vector3(-camCurXRot, 0, 0);
        transform.eulerAngles += new Vector3(0, look.x * lookSensitivity, 0);

    }

    // ---- Mobile API (called by MobileControlsUI buttons) ----
    public void TouchJump()
    {
        if (isGrounded())
            rig.AddForce(Vector3.up * jumpForce, ForceMode.Impulse);
    }

    public void TouchMove(Vector2 v)
    {
        currentMovementInput = v;
    }

    public void TouchLook(Vector2 delta)
    {
        mouseDelta += delta;
    }

    public void OnLookInput(InputAction.CallbackContext context)
    {
        mouseDelta = context.ReadValue<Vector2>();
    }

    public void OnMoveInput(InputAction.CallbackContext context)
    {
        //WASD ye basarsak yürüyecek.
        if (context.phase == InputActionPhase.Performed)
        {   
            //belirtilen yöne yürüyecek.
            currentMovementInput = context.ReadValue<Vector2>();
        }
        //basmayı kaldırırsak
        else if (context.phase == InputActionPhase.Canceled)
        {   
            //hareket duracak
            currentMovementInput = Vector2.zero;
        }
    }

    public void OnJumpInput(InputAction.CallbackContext context)
    {
        //space basarsak..
        if (context.phase == InputActionPhase.Started)
        {
            //yerde miyiz? ground layer
            if (isGrounded())
            {
                //zıpla
                rig.AddForce(Vector3.up*jumpForce, ForceMode.Impulse);
                
            }
        }
    }

    bool isGrounded()
    {
        Ray[] rays = new Ray[4]
        {
            new Ray (transform.position + (transform.forward * 0.2f)+(Vector3.up*0.01f),Vector3.down),
            new Ray(transform.position + (-transform.forward * 0.2f)+(Vector3.up*0.01f),Vector3.down),
            new Ray(transform.position + (transform.right * 0.2f)+(Vector3.up*0.01f),Vector3.down),
            new Ray(transform.position + (-transform.right * 0.2f)+(Vector3.up*0.01f),Vector3.down)

        };
        for (int i = 0; i < rays.Length; i++)
        {
            if (Physics.Raycast(rays[i], 0.1f, groundLayerMask))
            {
                return true;
            }
        }
        return false;
    }

    private void OnDrawGizmos()
    {
        Gizmos.color = Color.red;
        Gizmos.DrawRay(transform.position + (transform.forward * 0.2f), Vector3.down);
        Gizmos.DrawRay(transform.position + (-transform.forward * 0.2f),Vector3.down);
        Gizmos.DrawRay(transform.position + (transform.right * 0.2f),Vector3.down);
        Gizmos.DrawRay(transform.position + (-transform.right * 0.2f),Vector3.down);
        
    }

    public void ToggleCursor(bool toggle)
    {
        // On mobile there is no cursor — only gate camera look while UI is open
        if (!MobileInputManager.IsMobilePlatform)
            Cursor.lockState = toggle ? CursorLockMode.None : CursorLockMode.Locked;
        //can look set to opposite of toggle
        canLook = !toggle;
    }
}
