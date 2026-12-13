using System.Collections;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.InputSystem;

public class EquipBuildingKit : Equip
{
    public GameObject buildingWindow;
    private BuildingRecipe curRecipe;
    private buildingPreview currentBuildingPreview;

    public float placementUpdateRate = 0.03f;
    private float lastPlacementUpdateTime;
    public float placementMaxDistance = 5.0f;
    public LayerMask placementLayerMask;
    public Vector3 placementPosition;
    private bool canPlace;
    private float curYRot;
    public float rotateSpeed = 180.0f;

    private Camera cam;
    public static EquipBuildingKit instance;

    public bool HasPreview
    {
        get { return currentBuildingPreview != null; }
    }

    void Awake()
    {
        instance = this;
        cam = Camera.main;
    }

    void Start()
    {
        BuildingWindow window = FindObjectOfType<BuildingWindow>(true);
        if (window != null)
            buildingWindow = window.gameObject;
    }

    public override void OnAttackInput()
    {
        if (curRecipe == null || currentBuildingPreview == null || !canPlace)
            return;

        // Recheck costs at placement time; the inventory may have changed since the recipe was chosen.
        for (int i = 0; i < curRecipe.cost.Length; i++)
        {
            if (!Inventory.instance.HasItems(curRecipe.cost[i].item, curRecipe.cost[i].quantity))
                return;
        }

        Instantiate(curRecipe.spawnPrefab, currentBuildingPreview.transform.position, currentBuildingPreview.transform.rotation);

        for (int i = 0; i < curRecipe.cost.Length; i++)
        {
            for (int j = 0; j < curRecipe.cost[i].quantity; j++)
                Inventory.instance.RemoveItem(curRecipe.cost[i].item);
        }

        Destroy(currentBuildingPreview.gameObject);
        currentBuildingPreview = null;
        curRecipe = null;
        canPlace = false;
        curYRot = 0f;
    }

    public override void OnAltAttackInput()
    {
        if (buildingWindow == null)
            return;

        // The touch build button doubles as a close button while the recipe window is open.
        if (buildingWindow.activeSelf)
        {
            buildingWindow.SetActive(false);
            PlayerController.instance.ToggleCursor(false);
            return;
        }

        CancelPreview();
        buildingWindow.SetActive(true);
        PlayerController.instance.ToggleCursor(true);
    }

    public void SetNewBuildingRecipe(BuildingRecipe recipe)
    {
        if (recipe == null)
            return;

        CancelPreview();
        curRecipe = recipe;
        if (buildingWindow != null)
            buildingWindow.SetActive(false);
        PlayerController.instance.ToggleCursor(false);
        currentBuildingPreview = Instantiate(recipe.previewPrefab).GetComponent<buildingPreview>();
    }

    public void RotatePreview()
    {
        RotatePreviewBy(90f);
    }

    private void RotatePreviewBy(float degrees)
    {
        if (currentBuildingPreview == null)
            return;

        curYRot = Mathf.Repeat(curYRot + degrees, 360f);
    }

    private void CancelPreview()
    {
        if (currentBuildingPreview != null)
        {
            Destroy(currentBuildingPreview.gameObject);
            currentBuildingPreview = null;
        }
        curRecipe = null;
        canPlace = false;
        curYRot = 0f;
    }

    void Update()
    {
        if (curRecipe != null && currentBuildingPreview != null && Time.time - lastPlacementUpdateTime > placementUpdateRate)
        {
            lastPlacementUpdateTime = Time.time;
            Ray ray = cam.ScreenPointToRay(new Vector3(Screen.width / 2, Screen.height / 2, 0));
            RaycastHit hit;

            if (Physics.Raycast(ray, out hit, placementMaxDistance, placementLayerMask))
            {
                placementPosition = hit.point;
                currentBuildingPreview.transform.position = hit.point;
                Quaternion surfaceRotation = Quaternion.FromToRotation(Vector3.up, hit.normal);
                currentBuildingPreview.transform.rotation = Quaternion.AngleAxis(curYRot, hit.normal) * surfaceRotation;

                if (!currentBuildingPreview.CollidingWithObjects())
                {
                    if (!canPlace)
                        currentBuildingPreview.CanPlace();
                    canPlace = true;
                }
                else
                {
                    if (canPlace)
                        currentBuildingPreview.CannotPlace();
                    canPlace = false;
                }
            }
            else
            {
                if (canPlace)
                    currentBuildingPreview.CannotPlace();
                canPlace = false;
            }
        }

        if (Keyboard.current != null && Keyboard.current.rKey.isPressed)
            RotatePreviewBy(rotateSpeed * Time.deltaTime);
    }

    void OnDestroy()
    {
        if (currentBuildingPreview != null)
            Destroy(currentBuildingPreview.gameObject);
    }
}
