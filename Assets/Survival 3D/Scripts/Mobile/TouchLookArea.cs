using UnityEngine;
using UnityEngine.EventSystems;

/// <summary>
/// Invisible full-screen area (right ~60% of the screen) that turns
/// finger drags into camera look. Placed behind the buttons in the
/// Canvas hierarchy so buttons still receive their own touches.
/// Also works with mouse drag on desktop for testing.
/// </summary>
public class TouchLookArea : MonoBehaviour, IDragHandler
{
    public void OnDrag(PointerEventData eventData)
    {
        if (MobileInputManager.instance == null) return;
        // delta is in screen pixels; MobileInputManager applies sensitivity.
        MobileInputManager.instance.AddLookDelta(eventData.delta);
    }
}
