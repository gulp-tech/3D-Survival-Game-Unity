using System;
using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.InputSystem;
public class EquipManager : MonoBehaviour
{
    public Equip currentEquip;
    public Transform equipParent;
    private PlayerController controller;
    
    
    //s
    public static EquipManager instance;

    private void Awake()
    {
        instance = this;
        controller = GetComponent<PlayerController>();
    }

    public void OnAttackInput(InputAction.CallbackContext context)
    {
        if (context.phase == InputActionPhase.Performed && currentEquip != null && controller.canLook == true)
        {
            currentEquip.OnAttackInput();
        }
    }
    
    public void OnAltAttackInput(InputAction.CallbackContext context)
    {
        if (context.phase == InputActionPhase.Performed && currentEquip != null && controller.canLook == true)
        {
            currentEquip.OnAltAttackInput();
        }
    }

    public bool IsBuildingKitEquipped
    {
        get { return currentEquip is EquipBuildingKit; }
    }

    public bool HasBuildingPreview
    {
        get
        {
            EquipBuildingKit buildingKit = currentEquip as EquipBuildingKit;
            return buildingKit != null && buildingKit.HasPreview;
        }
    }

    public void AttackFromTouch()
    {
        if (currentEquip != null && controller != null && controller.canLook)
            currentEquip.OnAttackInput();
    }

    public void AltAttackFromTouch()
    {
        // Keep the build menu's close button usable while the cursor/look input is disabled.
        if (currentEquip != null && controller != null && (controller.canLook || currentEquip is EquipBuildingKit))
            currentEquip.OnAltAttackInput();
    }

    public void RotateBuildingFromTouch()
    {
        EquipBuildingKit buildingKit = currentEquip as EquipBuildingKit;
        if (buildingKit != null)
            buildingKit.RotatePreview();
    }

    public void EquipNewItem(ItemDatabase item)
    {
        UnEquipItem();
        currentEquip = Instantiate(item.equipPrefab, equipParent).GetComponent<Equip>();
    }

    public void UnEquipItem()
    {
        if (currentEquip != null)
        {
            Destroy(currentEquip.gameObject);
            currentEquip = null;
        }
    }
    
    
}
