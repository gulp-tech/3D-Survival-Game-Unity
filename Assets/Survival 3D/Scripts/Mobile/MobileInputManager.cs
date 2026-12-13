using System;
using UnityEngine;

/// <summary>
/// Central touch-input state for the mobile port.
/// VirtualJoystick writes MoveVector, TouchLookArea writes LookDelta,
/// MobileButton writes button events. PlayerController / EquipManager /
/// InteractionManager / Inventory read from here (or call the public
/// methods directly from the UI buttons).
/// Works on desktop too (mouse drag = look, WASD still works) so the
/// same build can be tested in the Editor with a mouse.
/// </summary>
public class MobileInputManager : MonoBehaviour
{
    public static MobileInputManager instance;

    [Header("Touch look")]
    public float touchLookSensitivity = 0.35f;
    public float touchLookDeadZone = 2f;

    /// <summary>Movement vector from the virtual joystick (-1..1, x = strafe, y = forward).</summary>
    public Vector2 MoveVector { get; private set; }

    /// <summary>Accumulated look delta for this frame (pixels). Consumed by PlayerController.</summary>
    public Vector2 LookDelta { get; private set; }

    public bool IsTouchActive { get; private set; }

    // Button events (fired by MobileButton)
    public event Action OnJumpPressed;
    public event Action OnAttackPressed;
    public event Action OnAltAttackPressed;
    public event Action OnInteractPressed;
    public event Action OnInventoryPressed;

    void Awake()
    {
        if (instance != null && instance != this)
        {
            Destroy(gameObject);
            return;
        }
        instance = this;
        DontDestroyOnLoad(gameObject);
    }

    void Update()
    {
        // Touch is considered active if the device reports a touchscreen
        // or if any touch is currently down. On desktop this stays false
        // unless the user enables "Simulate Touch" — mouse look still works
        // through PlayerController's Input System path.
        IsTouchActive = Touchscreen.current != null || Input.touchCount > 0
                        || Application.isMobilePlatform;
    }

    // ---- Called by VirtualJoystick ----
    public void SetMoveVector(Vector2 v)
    {
        MoveVector = v;
    }

    // ---- Called by TouchLookArea ----
    public void AddLookDelta(Vector2 delta)
    {
        if (delta.magnitude < touchLookDeadZone)
            return;
        LookDelta += delta * touchLookSensitivity;
    }

    /// <summary>Reads and resets the accumulated look delta (call once per frame).</summary>
    public Vector2 ConsumeLookDelta()
    {
        Vector2 d = LookDelta;
        LookDelta = Vector2.zero;
        return d;
    }

    // ---- Called by MobileButton ----
    public void PressJump() => OnJumpPressed?.Invoke();
    public void PressAttack() => OnAttackPressed?.Invoke();
    public void PressAltAttack() => OnAltAttackPressed?.Invoke();
    public void PressInteract() => OnInteractPressed?.Invoke();
    public void PressInventory() => OnInventoryPressed?.Invoke();

    /// <summary>True when running on a phone/tablet (or in a mobile build).</summary>
    public static bool IsMobilePlatform =>
        Application.isMobilePlatform ||
        SystemInfo.deviceType == DeviceType.Handheld;
}
