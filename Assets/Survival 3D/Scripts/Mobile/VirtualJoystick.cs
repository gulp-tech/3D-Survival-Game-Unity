using UnityEngine;
using UnityEngine.EventSystems;

/// <summary>
/// Floating virtual joystick (bottom-left). Drag anywhere in its
/// background area; the knob follows the finger and MoveVector is
/// written to MobileInputManager. On release the vector goes to zero.
/// </summary>
public class VirtualJoystick : MonoBehaviour, IPointerDownHandler, IDragHandler, IPointerUpHandler
{
    [Header("Refs (assigned by MobileControlsUI)")]
    public RectTransform background;
    public RectTransform knob;
    public float radius = 60f;

    private Vector2 origin;
    private bool active;

    public void OnPointerDown(PointerEventData eventData)
    {
        origin = eventData.position;
        active = true;
        // Move the whole joystick base to the touch point (floating joystick)
        if (background != null)
        {
            Vector2 local;
            RectTransformUtility.ScreenPointToLocalPointInRectangle(
                background.parent as RectTransform, eventData.position,
                eventData.pressEventCamera, out local);
            background.localPosition = local;
        }
        OnDrag(eventData);
    }

    public void OnDrag(PointerEventData eventData)
    {
        if (!active) return;
        Vector2 delta = eventData.position - origin;
        float dist = Mathf.Min(delta.magnitude, radius);
        Vector2 dir = delta.sqrMagnitude > 0f ? delta.normalized : Vector2.zero;

        if (knob != null)
            knob.localPosition = dir * dist;

        // y is forward on the joystick, x is strafe. Screen Y is up = forward.
        Vector2 move = new Vector2(dir.x * (dist / radius), dir.y * (dist / radius));
        if (MobileInputManager.instance != null)
            MobileInputManager.instance.SetMoveVector(move);
    }

    public void OnPointerUp(PointerEventData eventData)
    {
        active = false;
        if (knob != null) knob.localPosition = Vector2.zero;
        if (MobileInputManager.instance != null)
            MobileInputManager.instance.SetMoveVector(Vector2.zero);
    }

    void OnDisable()
    {
        if (MobileInputManager.instance != null)
            MobileInputManager.instance.SetMoveVector(Vector2.zero);
    }
}
