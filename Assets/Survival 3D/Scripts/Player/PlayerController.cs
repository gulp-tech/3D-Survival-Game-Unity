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
    [Range(0.02f, 0.4f)] public float touchLookSensitivity = 0.08f;

    private Vector2 mouseDelta;
    private Vector2 touchLookDelta;

    [HideInInspector]
    public bool canLook=true;

    void Start()
    {
        if (!Application.isMobilePlatform)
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
        if (Application.isMobilePlatform && GetComponent<MobileTouchControls>() == null)
            gameObject.AddComponent<MobileTouchControls>();
    }


    
    //fixeduptade kullanmamın sebebi 0.02 saniyede çalışıp her framede çalışmayarak fiziğin daha iyi çalışmasını sağlamak
    void FixedUpdate()
    {
        Move();
    }

    private void LateUpdate()
    {
        if (canLook)
            CameraLook();

        // Input System pointer deltas are frame-local. Clearing here also prevents a touch drag
        // from applying the same movement repeatedly on every LateUpdate.
        mouseDelta = Vector2.zero;
        touchLookDelta = Vector2.zero;
    }

    private void Move()
    {
        Vector2 movement = Vector2.ClampMagnitude(currentMovementInput, 1f);
        Vector3 dir = transform.forward * movement.y + transform.right * movement.x;
        dir *= moveSpeed;
        dir.y = rig.velocity.y;

        rig.velocity = dir;

    }

    private void CameraLook()
    {
        Vector2 lookDelta = mouseDelta * lookSensitivity + touchLookDelta * touchLookSensitivity;
        camCurXRot += lookDelta.y;
        camCurXRot = Mathf.Clamp(camCurXRot, minXLook, maxXLook);
        cameraContainer.localEulerAngles = new Vector3(-camCurXRot, 0, 0);
        transform.eulerAngles += new Vector3(0, lookDelta.x, 0);
    }

    public void OnLookInput(InputAction.CallbackContext context)
    {
        mouseDelta = context.ReadValue<Vector2>();
    }

    public void SetMobileMoveInput(Vector2 movement)
    {
        currentMovementInput = Vector2.ClampMagnitude(movement, 1f);
    }

    public void AddTouchLookDelta(Vector2 delta)
    {
        if (canLook)
            touchLookDelta += delta;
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
        if (context.phase == InputActionPhase.Started)
            TryJump();
    }

    public void TryJump()
    {
        if (isGrounded())
            rig.AddForce(Vector3.up * jumpForce, ForceMode.Impulse);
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
        if (!Application.isMobilePlatform)
            Cursor.lockState = toggle ? CursorLockMode.None : CursorLockMode.Locked;

        canLook = !toggle;
    }
}
