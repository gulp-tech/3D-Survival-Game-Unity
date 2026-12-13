import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { MTLLoader } from 'three/addons/loaders/MTLLoader.js';
import { OBJLoader } from 'three/addons/loaders/OBJLoader.js';
import { clone as cloneSkinned } from 'three/addons/utils/SkeletonUtils.js';

const GAME_BASE = new URL('./game/', document.baseURI);
const LOOK_CENTER = new THREE.Vector2(0, 0);
const WORLD_UP = new THREE.Vector3(0, 1, 0);
const TAU = Math.PI * 2;

const $ = (selector) => document.querySelector(selector);
const clamp = (value, low, high) => Math.max(low, Math.min(high, value));
const round = (value) => Math.round(value * 10) / 10;
const assetUrl = (path) => new URL(path, GAME_BASE).href;

function setText(selector, value) {
  const node = $(selector);
  if (node) node.textContent = String(value);
}

function setActive(selector, active) {
  const node = $(selector);
  if (node) node.classList.toggle('hidden', !active);
}

function colorFromItem(key) {
  if (key === 'iron') return 0xc7d6dc;
  if (key === 'stone') return 0x909394;
  if (key === 'log') return 0x8a5534;
  if (key === 'apple') return 0xdf4050;
  if (key === 'orange') return 0xf39a3e;
  if (key === 'banana') return 0xf2d55e;
  if (key === 'coconut') return 0x805231;
  if (key === 'meat') return 0xa84a42;
  if (key === 'axe') return 0x938b7c;
  if (key === 'pickaxe') return 0xa5b0b6;
  if (key === 'sword') return 0xc1d2d8;
  return 0xb6c4ad;
}

function itemKeyFromPrefab(instance) {
  if (instance.item) return instance.item;
  const name = String(instance.prefab || '').split('/').pop()?.replace(/^Item\s+/i, '').replace(/\.prefab$/i, '');
  return name ? name.toLowerCase().replace(/[^a-z0-9]+/g, '-') : null;
}

class SurvivalGame {
  constructor({ sceneData, items, recipes, buildings, models }) {
    this.sceneData = sceneData;
    this.items = new Map(items.map((item) => [item.key, item]));
    this.recipes = recipes;
    this.buildings = buildings;
    this.models = models;
    this.canvas = $('#world');
    this.loadingLabel = $('#loading-message');
    this.loadingProgress = $('#loading-progress');

    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color('#91c7d9');
    this.scene.fog = new THREE.Fog('#91c7d9', 190, 720);
    this.camera = new THREE.PerspectiveCamera(70, 1, 0.08, 1100);
    this.camera.rotation.order = 'YXZ';
    this.camera.position.set(0, 1.8, 0);
    this.player = new THREE.Vector3(0, 0, 0);
    this.yaw = 0;
    this.pitch = 0;
    this.verticalVelocity = 0;
    this.grounded = false;
    this.moveInput = new THREE.Vector2(0, 0);
    this.keys = new Set();
    this.gameRunning = false;
    this.paused = false;
    this.activePanel = null;
    this.startedOnce = false;
    this.dayClock = Number(sceneData.dayNight?.startTime ?? 0.25);
    this.dayNumber = 1;
    this.worldElapsed = 0;
    this.lastFrame = performance.now();
    this.lastHudRefresh = 0;
    this.nextAttackAt = 0;
    this.selectedSlot = -1;
    this.equippedKey = null;
    this.currentTarget = null;
    this.placement = null;
    this.toastTimer = 0;
    this.inventory = Array(16).fill(null);
    this.entities = [];
    this.aimMeshes = [];
    this.groundMeshes = [];
    this.mixers = [];
    this.modelPromises = new Map();
    this.texturePromises = new Map();
    this.materialVariants = new Map();
    this.textureLoader = new THREE.TextureLoader();
    this.gltfLoader = new GLTFLoader();
    this.objLoader = new OBJLoader();
    this.mtlLoader = new MTLLoader();
    this.raycaster = new THREE.Raycaster();
    this.downRaycaster = new THREE.Raycaster();
    this.sceneRoot = new THREE.Group();
    this.sceneRoot.name = 'Original Unity Game scene';
    this.scene.add(this.sceneRoot);
    this.worldGroup = new THREE.Group();
    this.staticGroup = new THREE.Group();
    this.dynamicGroup = new THREE.Group();
    this.worldGroup.add(this.staticGroup, this.dynamicGroup);
    this.sceneRoot.add(this.worldGroup);

    this.needs = {
      health: Number(sceneData.player.health ?? 100),
      hunger: Number(sceneData.player.hunger ?? 400),
      thirst: Number(sceneData.player.thirst ?? 400),
      sleep: Number(sceneData.player.sleep ?? 300),
    };
    this.maxNeeds = {
      health: Number(sceneData.player.healthMax ?? 100),
      hunger: Number(sceneData.player.hungerMax ?? 600),
      thirst: Number(sceneData.player.thirstMax ?? 600),
      sleep: Number(sceneData.player.sleepMax ?? 600),
    };

    this.createLighting();
    this.createRenderer();
    this.createWater();
    this.bindUI();
    this.bindControls();
    this.resize();
    window.addEventListener('resize', () => this.resize());
    window.addEventListener('orientationchange', () => setTimeout(() => this.resize(), 180));
    window.addEventListener('contextmenu', (event) => event.preventDefault());
    window.handleBack = () => this.handleBack();
  }

  createRenderer() {
    try {
      this.renderer = new THREE.WebGLRenderer({
        canvas: this.canvas,
        antialias: false,
        alpha: false,
        powerPreference: 'high-performance',
        stencil: false,
        depth: true,
        preserveDrawingBuffer: false,
      });
    } catch (error) {
      throw new Error(`WebGL could not be started: ${error.message}`);
    }
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.12;
    this.renderer.shadowMap.enabled = false;
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
    this.renderer.setClearColor('#91c7d9', 1);
  }

  createLighting() {
    this.hemisphere = new THREE.HemisphereLight(0xe4f4ff, 0x42614a, 1.8);
    this.scene.add(this.hemisphere);
    this.sun = new THREE.DirectionalLight(0xffefcf, 2.0);
    this.sun.position.set(80, 140, -30);
    this.scene.add(this.sun);
    this.moon = new THREE.DirectionalLight(0x9daee4, 0.0);
    this.moon.position.set(-60, 90, 40);
    this.scene.add(this.moon);
  }

  createWater() {
    const geometry = new THREE.PlaneGeometry(6000, 6000, 1, 1);
    const material = new THREE.MeshStandardMaterial({
      color: 0x268aa0,
      roughness: 0.46,
      metalness: 0.03,
      transparent: true,
      opacity: 0.84,
      side: THREE.DoubleSide,
    });
    const sea = new THREE.Mesh(geometry, material);
    sea.name = 'Port water surface';
    sea.rotation.x = -Math.PI / 2;
    sea.position.y = -34;
    sea.receiveShadow = false;
    this.scene.add(sea);
    this.sea = sea;
  }

  resize() {
    if (!this.renderer) return;
    const width = Math.max(1, window.innerWidth);
    const height = Math.max(1, window.innerHeight);
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
    this.renderer.setSize(width, height, false);
    this.camera.aspect = width / height;
    this.camera.updateProjectionMatrix();
    setActive('#rotate-hint', window.matchMedia('(orientation: portrait) and (max-width: 720px)').matches);
  }

  async preloadModels() {
    const ids = new Set();
    for (const instance of this.sceneData.instances) if (instance.model) ids.add(instance.model);
    for (const item of this.items.values()) {
      if (item.dropPrefab) ids.add(item.dropPrefab);
      if (item.equipPrefab) ids.add(item.equipPrefab);
    }
    for (const building of this.buildings) {
      if (building.model) ids.add(building.model);
      if (building.previewModel) ids.add(building.previewModel);
    }
    const list = [...ids].filter((id) => this.models[id]);
    let finished = 0;
    const total = Math.max(list.length, 1);
    await Promise.all(list.map(async (id) => {
      try {
        await this.modelTemplate(id);
      } catch (error) {
        console.warn(`Model ${id} was skipped`, error);
      } finally {
        finished += 1;
        this.setLoadingProgress(7 + finished / total * 80, `Loading island models… ${finished}/${total}`);
      }
    }));

    const texturePaths = new Set();
    for (const instance of this.sceneData.instances) if (instance.material?.texture) texturePaths.add(instance.material.texture);
    for (const item of this.items.values()) {
      if (item.dropMaterial?.texture) texturePaths.add(item.dropMaterial.texture);
      if (item.equipMaterial?.texture) texturePaths.add(item.equipMaterial.texture);
    }
    for (const building of this.buildings) if (building.material?.texture) texturePaths.add(building.material.texture);
    await Promise.all([...texturePaths].map((path) => this.texture(path).catch((error) => console.warn('Texture skipped', path, error))));
  }

  setLoadingProgress(percent, message) {
    if (this.loadingProgress) this.loadingProgress.style.width = `${clamp(percent, 0, 100)}%`;
    if (this.loadingLabel && message) this.loadingLabel.textContent = message;
  }

  async modelTemplate(id) {
    if (!id || !this.models[id]) return null;
    if (this.modelPromises.has(id)) return this.modelPromises.get(id);
    const promise = this.loadModelTemplate(this.models[id]);
    this.modelPromises.set(id, promise);
    return promise;
  }

  async loadModelTemplate(description) {
    let root;
    let animations = [];
    if (description.format === 'glb') {
      const gltf = await this.gltfLoader.loadAsync(assetUrl(description.file));
      root = gltf.scene;
      animations = gltf.animations || [];
      this.selectMobileLod(root);
    } else if (description.format === 'obj') {
      if (description.mtl) {
        const materials = await this.mtlLoader.loadAsync(assetUrl(`models/${description.mtl}`));
        materials.preload();
        root = await new OBJLoader().setMaterials(materials).loadAsync(assetUrl(description.file));
      } else {
        root = await new OBJLoader().loadAsync(assetUrl(description.file));
      }
    } else {
      throw new Error(`Unknown source mesh format: ${description.format}`);
    }
    root.traverse((object) => {
      if (!object.isMesh) return;
      object.castShadow = false;
      object.receiveShadow = false;
      object.frustumCulled = true;
      if (object.geometry && !object.geometry.boundingSphere) object.geometry.computeBoundingSphere();
      if (object.material) {
        const materials = Array.isArray(object.material) ? object.material : [object.material];
        for (const material of materials) material.needsUpdate = true;
      }
    });
    return { root, animations };
  }

  selectMobileLod(root) {
    const meshes = [];
    root.traverse((object) => { if (object.isMesh) meshes.push(object); });
    const lodNumbers = new Set();
    for (const mesh of meshes) {
      const match = mesh.name.match(/LOD(\d+)/i);
      if (match) lodNumbers.add(Number(match[1]));
    }
    if (!lodNumbers.size) return;
    const preferred = lodNumbers.has(1) ? 1 : (lodNumbers.has(0) ? 0 : Math.max(...lodNumbers));
    for (const mesh of meshes) {
      const match = mesh.name.match(/LOD(\d+)/i);
      if (match) mesh.visible = Number(match[1]) === preferred;
    }
  }

  async texture(path) {
    if (!path) return null;
    if (this.texturePromises.has(path)) return this.texturePromises.get(path);
    const promise = this.textureLoader.loadAsync(assetUrl(path)).then((texture) => {
      texture.colorSpace = THREE.SRGBColorSpace;
      texture.flipY = false;
      texture.anisotropy = Math.min(4, this.renderer.capabilities.getMaxAnisotropy());
      texture.generateMipmaps = true;
      texture.minFilter = THREE.LinearMipmapLinearFilter;
      texture.magFilter = THREE.LinearFilter;
      texture.needsUpdate = true;
      return texture;
    });
    this.texturePromises.set(path, promise);
    return promise;
  }

  async applyMaterial(root, materialInfo, modelId, kind) {
    const config = materialInfo || {};
    const map = config.texture ? await this.texture(config.texture).catch(() => null) : null;
    const variantKey = `${modelId}|${JSON.stringify(config)}|${kind}`;
    let variant = this.materialVariants.get(variantKey);
    if (!variant) {
      variant = new Map();
      this.materialVariants.set(variantKey, variant);
    }
    root.traverse((object) => {
      if (!object.isMesh || !object.material) return;
      const original = Array.isArray(object.material) ? object.material : [object.material];
      const customized = original.map((source, index) => {
        const key = `${index}:${source.uuid}`;
        if (variant.has(key)) return variant.get(key);
        const material = source.clone();
        if (map) material.map = map;
        if (config.color && config.color.length >= 3) {
          material.color.setRGB(config.color[0], config.color[1], config.color[2]);
          if (map) material.color.setRGB(1, 1, 1);
        }
        if (config.alphaTest > 0) material.alphaTest = config.alphaTest;
        if (kind === 'tree' || kind === 'cactus') material.alphaTest = Math.max(material.alphaTest || 0, 0.24);
        if (kind === 'water') {
          material.transparent = true;
          material.opacity = 0.7;
          material.roughness = 0.32;
        }
        if (kind === 'tree' || kind === 'cactus' || kind === 'water') material.side = THREE.DoubleSide;
        material.needsUpdate = true;
        variant.set(key, material);
        return material;
      });
      object.material = Array.isArray(object.material) ? customized : customized[0];
    });
  }

  async renderable(modelId, materialInfo, kind) {
    if (modelId) {
      const template = await this.modelTemplate(modelId).catch(() => null);
      if (template?.root) {
        const root = cloneSkinned(template.root);
        await this.applyMaterial(root, materialInfo, modelId, kind);
        return { root, animations: template.animations || [] };
      }
    }
    return { root: this.fallbackModel(kind), animations: [] };
  }

  fallbackModel(kind, itemKey = null) {
    const group = new THREE.Group();
    const key = itemKey || 'unknown';
    if (kind === 'pickup') {
      const color = colorFromItem(key);
      const geometry = key === 'log'
        ? new THREE.CylinderGeometry(0.1, 0.13, 0.62, 7)
        : (['stone', 'iron'].includes(key) ? new THREE.IcosahedronGeometry(0.17, 0) : new THREE.SphereGeometry(0.16, 10, 8));
      const mesh = new THREE.Mesh(geometry, new THREE.MeshStandardMaterial({ color, roughness: 0.82, flatShading: true }));
      if (key === 'log') mesh.rotation.z = Math.PI / 2.8;
      group.add(mesh);
      if (['apple', 'orange', 'banana', 'coconut'].includes(key)) {
        const leaf = new THREE.Mesh(new THREE.ConeGeometry(0.045, 0.11, 4), new THREE.MeshStandardMaterial({ color: 0x54a359, roughness: 0.8, flatShading: true }));
        leaf.position.set(0.02, 0.15, 0);
        group.add(leaf);
      }
    } else if (kind === 'tree' || kind === 'cactus') {
      const trunk = new THREE.Mesh(new THREE.CylinderGeometry(0.25, 0.35, 3.5, 6), new THREE.MeshStandardMaterial({ color: 0x87603a, flatShading: true }));
      trunk.position.y = 1.75;
      const crown = new THREE.Mesh(new THREE.IcosahedronGeometry(1.35, 1), new THREE.MeshStandardMaterial({ color: 0x6fb843, flatShading: true }));
      crown.position.y = 3.7;
      group.add(trunk, crown);
    } else if (kind === 'stone' || kind === 'iron') {
      const rock = new THREE.Mesh(new THREE.DodecahedronGeometry(0.85, 0), new THREE.MeshStandardMaterial({ color: kind === 'iron' ? 0xabb7bd : 0x737b7d, flatShading: true }));
      rock.position.y = 0.6;
      group.add(rock);
    } else if (kind === 'enemy') {
      const body = new THREE.Mesh(new THREE.IcosahedronGeometry(0.55, 1), new THREE.MeshStandardMaterial({ color: 0x8b7766, flatShading: true }));
      body.position.y = 0.72;
      group.add(body);
    } else {
      const marker = new THREE.Mesh(new THREE.IcosahedronGeometry(0.45, 0), new THREE.MeshStandardMaterial({ color: 0xd7bd83, flatShading: true }));
      marker.position.y = 0.45;
      group.add(marker);
    }
    return { root: group, animations: [] };
  }

  async createEntity(instance, { dynamic = false, building = null } = {}) {
    const kind = instance.kind || 'decor';
    const modelId = instance.model || (building ? building.model : null);
    const materialInfo = instance.material || building?.material || {};
    const itemKey = instance.item || itemKeyFromPrefab(instance);
    const render = !modelId && kind === 'pickup'
      ? { root: this.fallbackModel(kind, itemKey), animations: [] }
      : await this.renderable(modelId, materialInfo, kind);
    const root = render.root;
    root.name = instance.name || building?.name || 'World object';
    const position = instance.position || [0, 0, 0];
    const rotation = instance.rotation || [0, 0, 0, 1];
    const scale = instance.scale || [1, 1, 1];
    root.position.set(position[0] || 0, position[1] || 0, position[2] || 0);
    root.quaternion.set(rotation[0] || 0, rotation[1] || 0, rotation[2] || 0, rotation[3] ?? 1);
    root.scale.set(scale[0] || 1, scale[1] || 1, scale[2] || 1);

    const data = structuredClone(instance.data || {});
    const entity = {
      id: String(instance.id || `dynamic-${Math.random().toString(36).slice(2)}`),
      name: instance.name || building?.name || this.items.get(itemKey)?.name || 'Object',
      kind,
      item: itemKey,
      buildingKey: building?.key || null,
      data,
      root,
      model: modelId,
      dynamic,
      removed: false,
      dead: false,
      health: Number(data.health || 0),
      capacity: Number(data.capacity || 0),
      capacity1: Number(data.capacityitem1 || 0),
      capacity2: Number(data.capacityitem2 || 0),
      item1: data.itemToGive || null,
      item2: data.itemtoGive2 || null,
      drops: data.drops || [],
      aiType: data.aiType || 'passive',
      stateTimer: Math.random() * 3,
      wanderAngle: Math.random() * TAU,
      attackAt: 0,
      radius: kind === 'tree' || kind === 'cactus' ? 1.25 : (kind === 'stone' || kind === 'iron' ? 0.9 : (kind === 'building' ? 1.2 : 0.35)),
      mixer: null,
      materialInfo,
    };
    root.userData.entity = entity;
    root.traverse((object) => {
      if (object.isMesh) {
        object.userData.entity = entity;
        if (kind === 'terrain' && object.visible) this.groundMeshes.push(object);
        if (['pickup', 'tree', 'cactus', 'stone', 'iron', 'enemy', 'building'].includes(kind)) this.aimMeshes.push(object);
      }
    });
    if (render.animations.length && kind === 'enemy') {
      entity.mixer = new THREE.AnimationMixer(root);
      entity.mixer.clipAction(render.animations[0]).play();
      this.mixers.push(entity.mixer);
    }
    (dynamic ? this.dynamicGroup : this.staticGroup).add(root);
    this.entities.push(entity);
    return entity;
  }

  async resetWorld() {
    this.closePanel(true);
    this.removePlacement();
    for (const entity of this.entities) entity.root.removeFromParent();
    this.entities.length = 0;
    this.aimMeshes.length = 0;
    this.groundMeshes.length = 0;
    this.mixers.length = 0;
    this.staticGroup.clear();
    this.dynamicGroup.clear();
    this.inventory = Array(16).fill(null);
    this.selectedSlot = -1;
    this.equippedKey = null;
    this.currentTarget = null;
    this.dayNumber = 1;
    this.dayClock = Number(this.sceneData.dayNight?.startTime ?? 0.25);
    this.worldElapsed = 0;
    this.needs = {
      health: Number(this.sceneData.player.health ?? 100),
      hunger: Number(this.sceneData.player.hunger ?? 400),
      thirst: Number(this.sceneData.player.thirst ?? 400),
      sleep: Number(this.sceneData.player.sleep ?? 300),
    };
    this.player.set(0, 0, 0);
    const rotation = new THREE.Quaternion(...(this.sceneData.player.rotation || [0, 0, 0, 1]));
    const playerEuler = new THREE.Euler().setFromQuaternion(rotation, 'YXZ');
    this.yaw = playerEuler.y;
    this.pitch = 0;
    this.verticalVelocity = 0;

    const instances = this.sceneData.instances;
    let created = 0;
    await Promise.all(instances.map(async (instance) => {
      try {
        await this.createEntity(instance);
      } catch (error) {
        console.warn(`Source instance ${instance.name} was skipped`, error);
      } finally {
        created += 1;
        if (!this.startedOnce) this.setLoadingProgress(88 + created / instances.length * 10, 'Restoring the original Game scene…');
      }
    }));
    this.updateCamera();
    this.snapPlayerToSourceTerrain();
    this.refreshInventory();
    this.updateHud(true);
  }

  snapPlayerToSourceTerrain() {
    if (!this.groundMeshes.length) return;
    this.scene.updateMatrixWorld(true);
    this.downRaycaster.set(new THREE.Vector3(this.player.x, 160, this.player.z), new THREE.Vector3(0, -1, 0));
    this.downRaycaster.far = 300;
    const hits = this.downRaycaster.intersectObjects(this.groundMeshes, false);
    if (hits.length) {
      this.player.y = hits[0].point.y;
      this.grounded = true;
    }
  }

  createMenuView() {
    // The source menu opens the same island scene after New Game. The port keeps the actual
    // starting landscape behind its title card rather than substituting a stock screenshot.
    this.updateCamera();
    this.updateEnvironment(0);
  }

  bindUI() {
    $('#new-game')?.addEventListener('click', () => this.startNewGame());
    $('#show-instructions')?.addEventListener('click', () => setActive('#instructions-screen', true));
    $('#instructions-done')?.addEventListener('click', () => setActive('#instructions-screen', false));
    document.querySelectorAll('[data-close="instructions-screen"]').forEach((button) => button.addEventListener('click', () => setActive('#instructions-screen', false)));
    $('#inventory-toggle')?.addEventListener('click', () => this.toggleInventory());
    $('#build-toggle')?.addEventListener('click', () => this.toggleBuildMenu());
    $('#pause-toggle')?.addEventListener('click', () => this.togglePause());
    $('#resume-game')?.addEventListener('click', () => this.resume());
    $('#return-menu')?.addEventListener('click', () => this.returnToMenu());
    $('#death-menu')?.addEventListener('click', () => this.returnToMenu());
    $('#restart-game')?.addEventListener('click', () => this.startNewGame());
    $('#sleep-until-morning')?.addEventListener('click', () => this.sleepUntilMorning());
    $('#equip-item')?.addEventListener('click', () => this.equipSelected());
    $('#use-item')?.addEventListener('click', () => this.useSelected());
    $('#drop-item')?.addEventListener('click', () => this.dropSelected());
    $('#jump-button')?.addEventListener('click', () => this.jump());
    $('#interact-button')?.addEventListener('click', () => this.interact());
    $('#attack-button')?.addEventListener('click', () => this.attack());
    $('#rotate-button')?.addEventListener('click', () => this.rotatePlacement());
    document.querySelectorAll('[data-close-panel]').forEach((button) => button.addEventListener('click', () => this.closePanel()));
    $('#modal-layer')?.addEventListener('pointerdown', (event) => {
      if (event.target.id === 'modal-layer') this.closePanel();
    });
  }

  bindControls() {
    const joystick = $('.joystick-ring');
    const knob = $('#joystick-knob');
    let joystickPointer = null;
    let lookPointer = null;
    let lastLook = null;

    const updateJoystick = (event) => {
      const rect = joystick.getBoundingClientRect();
      const radius = rect.width * 0.36;
      const dx = event.clientX - (rect.left + rect.width / 2);
      const dy = event.clientY - (rect.top + rect.height / 2);
      const length = Math.max(1, Math.hypot(dx, dy));
      const scale = Math.min(1, radius / length);
      const x = dx * scale;
      const y = dy * scale;
      this.moveInput.set(x / radius, -y / radius).clampLength(0, 1);
      knob.style.transform = `translate(calc(-50% + ${x}px), calc(-50% + ${y}px))`;
    };

    joystick?.addEventListener('pointerdown', (event) => {
      if (joystickPointer !== null) return;
      joystickPointer = event.pointerId;
      joystick.setPointerCapture(event.pointerId);
      updateJoystick(event);
      event.preventDefault();
    });
    joystick?.addEventListener('pointermove', (event) => {
      if (event.pointerId === joystickPointer) updateJoystick(event);
    });
    const endJoystick = (event) => {
      if (event.pointerId !== joystickPointer) return;
      joystickPointer = null;
      this.moveInput.set(0, 0);
      knob.style.transform = 'translate(-50%,-50%)';
    };
    joystick?.addEventListener('pointerup', endJoystick);
    joystick?.addEventListener('pointercancel', endJoystick);
    joystick?.addEventListener('lostpointercapture', endJoystick);

    this.canvas.addEventListener('pointerdown', (event) => {
      if (!this.gameRunning || this.paused || this.activePanel || lookPointer !== null) return;
      if (event.pointerType === 'mouse' && event.button !== 0) return;
      lookPointer = event.pointerId;
      lastLook = { x: event.clientX, y: event.clientY };
      try { this.canvas.setPointerCapture(event.pointerId); } catch (_) { /* No capture on older WebViews. */ }
      event.preventDefault();
    });
    this.canvas.addEventListener('pointermove', (event) => {
      if (event.pointerId !== lookPointer || !lastLook) return;
      const dx = event.clientX - lastLook.x;
      const dy = event.clientY - lastLook.y;
      lastLook = { x: event.clientX, y: event.clientY };
      this.look(dx, dy);
    });
    const endLook = (event) => {
      if (event.pointerId === lookPointer) {
        lookPointer = null;
        lastLook = null;
      }
    };
    this.canvas.addEventListener('pointerup', endLook);
    this.canvas.addEventListener('pointercancel', endLook);
    this.canvas.addEventListener('lostpointercapture', endLook);

    window.addEventListener('keydown', (event) => {
      const key = event.key.toLowerCase();
      if (['w', 'a', 's', 'd', 'arrowup', 'arrowdown', 'arrowleft', 'arrowright', ' '].includes(key)) event.preventDefault();
      this.keys.add(key);
      if (event.repeat) return;
      if (key === 'escape') this.togglePause();
      if (key === 'tab' || key === 'i') { event.preventDefault(); this.toggleInventory(); }
      if (key === 'e') this.interact();
      if (key === ' ') this.jump();
      if (key === 'f') this.attack();
      if (key === 'r') this.rotatePlacement();
      if (key === 'b') this.toggleBuildMenu();
    }, { passive: false });
    window.addEventListener('keyup', (event) => this.keys.delete(event.key.toLowerCase()));
    window.addEventListener('blur', () => {
      this.keys.clear();
      this.moveInput.set(0, 0);
    });
  }

  look(dx, dy) {
    if (!this.gameRunning || this.paused || this.activePanel) return;
    const scale = (Math.PI / 180) * 0.08;
    this.yaw += dx * scale;
    this.pitch = clamp(this.pitch - dy * scale, -1.34, 1.34);
  }

  async startNewGame() {
    this.paused = false;
    this.gameRunning = false;
    setActive('#death-panel', false);
    this.setLoadingProgress(3, 'Starting a fresh run…');
    setActive('#loading-screen', true);
    await this.resetWorld();
    this.startedOnce = true;
    this.gameRunning = true;
    this.worldElapsed = 0;
    setActive('#loading-screen', false);
    setActive('#menu-screen', false);
    setActive('#instructions-screen', false);
    setActive('#hud', true);
    this.updateHud(true);
    this.toast('Find the starter tools near the clearing.');
  }

  returnToMenu() {
    this.gameRunning = false;
    this.paused = false;
    this.closePanel(true);
    this.equippedKey = null;
    this.updateHud(true);
    setActive('#hud', false);
    setActive('#death-panel', false);
    setActive('#pause-panel', false);
    setActive('#menu-screen', true);
    this.createMenuView();
  }

  togglePause() {
    if (!this.gameRunning) return;
    if (this.paused) this.resume();
    else this.pause();
  }

  pause() {
    if (!this.gameRunning || this.paused) return;
    this.closePanel(true);
    this.paused = true;
    this.moveInput.set(0, 0);
    setActive('#pause-panel', true);
    setActive('#modal-layer', true);
  }

  resume() {
    this.paused = false;
    setActive('#pause-panel', false);
    if (this.activePanel) setActive('#modal-layer', true);
    else setActive('#modal-layer', false);
  }

  handleBack() {
    if (this.activePanel) { this.closePanel(); return true; }
    if (this.paused) { this.resume(); return true; }
    if (this.gameRunning) { this.pause(); return true; }
    return false;
  }

  openPanel(name) {
    if (!this.gameRunning || this.paused) return;
    this.closePanel(true);
    this.activePanel = name;
    setActive('#modal-layer', true);
    setActive(`#${name}-panel`, true);
    if (name === 'inventory') this.refreshInventory();
    if (name === 'crafting') this.renderRecipes();
    if (name === 'building') this.renderBuildings();
  }

  closePanel(force = false) {
    const panels = ['inventory', 'crafting', 'building', 'sleep', 'pause', 'death'];
    for (const panel of panels) setActive(`#${panel}-panel`, false);
    if (force || this.activePanel) this.activePanel = null;
    if (this.paused || ['pause', 'death'].includes(this.activePanel)) {
      setActive('#modal-layer', true);
      setActive('#pause-panel', this.paused);
      setActive('#death-panel', this.needs.health <= 0);
    } else {
      setActive('#modal-layer', false);
    }
  }

  toggleInventory() {
    if (!this.gameRunning || this.paused) return;
    if (this.activePanel === 'inventory') this.closePanel();
    else this.openPanel('inventory');
  }

  toggleBuildMenu() {
    if (!this.gameRunning || this.paused || this.equippedKey !== 'building-kit') return;
    if (this.activePanel === 'building') this.closePanel();
    else {
      this.removePlacement();
      this.openPanel('building');
    }
  }

  jump() {
    if (!this.gameRunning || this.paused || this.activePanel || !this.grounded) return;
    this.verticalVelocity = Math.sqrt(Math.max(0, Number(this.sceneData.player.jumpForce || 82)) * 0.42);
    this.grounded = false;
  }

  keyboardMove() {
    let x = this.moveInput.x;
    let y = this.moveInput.y;
    if (this.keys.has('a') || this.keys.has('arrowleft')) x -= 1;
    if (this.keys.has('d') || this.keys.has('arrowright')) x += 1;
    if (this.keys.has('w') || this.keys.has('arrowup')) y += 1;
    if (this.keys.has('s') || this.keys.has('arrowdown')) y -= 1;
    const length = Math.hypot(x, y);
    if (length > 1) { x /= length; y /= length; }
    return { x, y };
  }

  updatePlayer(dt) {
    if (this.activePanel || this.paused) return;
    const input = this.keyboardMove();
    const speed = Number(this.sceneData.player.moveSpeed || 4.8);
    const forwardX = Math.sin(this.yaw);
    const forwardZ = Math.cos(this.yaw);
    const rightX = Math.cos(this.yaw);
    const rightZ = -Math.sin(this.yaw);
    let nextX = this.player.x + (forwardX * input.y + rightX * input.x) * speed * dt;
    let nextZ = this.player.z + (forwardZ * input.y + rightZ * input.x) * speed * dt;
    const collided = this.collides(nextX, nextZ);
    if (collided) {
      if (!this.collides(nextX, this.player.z)) nextZ = this.player.z;
      else if (!this.collides(this.player.x, nextZ)) nextX = this.player.x;
      else { nextX = this.player.x; nextZ = this.player.z; }
    }
    this.player.x = nextX;
    this.player.z = nextZ;

    this.verticalVelocity -= 18.5 * dt;
    this.player.y += this.verticalVelocity * dt;
    this.updateGround(dt);
    if (this.player.y < -36) {
      this.player.set(0, 10, 0);
      this.verticalVelocity = 0;
      this.toast('You were returned to the island.');
    }
    this.updateCamera();
  }

  collides(x, z) {
    for (const entity of this.entities) {
      if (entity.removed || !['tree', 'cactus', 'stone', 'iron', 'building'].includes(entity.kind)) continue;
      const radius = entity.radius + (entity.kind === 'tree' || entity.kind === 'cactus' ? 0.1 : 0.33);
      const dx = x - entity.root.position.x;
      const dz = z - entity.root.position.z;
      if (dx * dx + dz * dz < radius * radius) return true;
    }
    return false;
  }

  updateGround(dt) {
    if (!this.groundMeshes.length) return;
    this.scene.updateMatrixWorld(true);
    this.downRaycaster.set(new THREE.Vector3(this.player.x, this.player.y + 8, this.player.z), new THREE.Vector3(0, -1, 0));
    this.downRaycaster.far = 20;
    const hits = this.downRaycaster.intersectObjects(this.groundMeshes, false);
    const hit = hits.find((candidate) => candidate.point.y < this.player.y + 3);
    if (hit) {
      const groundY = hit.point.y;
      if (this.verticalVelocity <= 0 && this.player.y <= groundY + 0.12 && this.player.y >= groundY - 1.2) {
        this.player.y = groundY;
        this.verticalVelocity = 0;
        this.grounded = true;
      } else if (this.grounded && Math.abs(this.player.y - groundY) <= 0.7 && this.verticalVelocity <= 0) {
        this.player.y = groundY;
      } else {
        this.grounded = false;
      }
    } else {
      this.grounded = false;
    }
  }

  updateCamera() {
    this.camera.position.set(this.player.x, this.player.y + 1.8, this.player.z);
    this.camera.rotation.set(this.pitch, this.yaw + Math.PI, 0, 'YXZ');
    this.camera.updateMatrixWorld(true);
  }

  currentForward(out = new THREE.Vector3()) {
    return this.camera.getWorldDirection(out).normalize();
  }

  updateDayNight(dt) {
    const duration = Math.max(120, Number(this.sceneData.dayNight?.duration || 400));
    const previous = this.dayClock;
    this.dayClock = (this.dayClock + dt / duration) % 1;
    if (this.dayClock < previous) this.dayNumber += 1;
    this.worldElapsed += dt;
    this.updateEnvironment(this.dayClock);
  }

  updateEnvironment(clock) {
    // The source DayNight component starts at 06:00 and advances one complete cycle in 400 seconds.
    const daylight = clamp(Math.sin(Math.PI * clock), 0, 1);
    const sunrise = clamp(Math.sin(TAU * (clock - 0.25)), -1, 1);
    const skyNight = new THREE.Color(0x1b2746);
    const skyDay = new THREE.Color(0x9dddf1);
    const sky = skyNight.clone().lerp(skyDay, 0.22 + daylight * 0.78);
    this.scene.background.copy(sky);
    this.scene.fog.color.copy(sky);
    this.hemisphere.intensity = 0.18 + daylight * 1.65;
    this.sun.intensity = daylight * 2.5;
    this.moon.intensity = (1 - daylight) * 0.42;
    this.sun.color.setRGB(1, 0.79 + daylight * 0.16, 0.53 + daylight * 0.37);
    this.sun.position.set(Math.cos(TAU * (clock - 0.25)) * 130, Math.max(4, sunrise * 130), Math.sin(TAU * (clock - 0.25)) * 100);
    this.moon.position.set(-this.sun.position.x, Math.max(25, -this.sun.position.y), -this.sun.position.z);
    this.sea.material.color.copy(new THREE.Color(0x0b536a).lerp(new THREE.Color(0x278da0), daylight));
  }

  updateNeeds(dt) {
    const config = this.sceneData.player;
    this.needs.hunger = Math.max(0, this.needs.hunger - Number(config.hungerDecay || 1) * dt);
    this.needs.thirst = Math.max(0, this.needs.thirst - Number(config.thirstDecay || 1) * dt);
    this.needs.sleep = Math.max(0, this.needs.sleep - Number(config.sleepDecay || 1) * dt);
    if (this.needs.hunger <= 0) this.needs.health = Math.max(0, this.needs.health - Number(config.hungerHealthDecay || 2) * dt);
    if (this.needs.thirst <= 0) this.needs.health = Math.max(0, this.needs.health - Number(config.thirstHealthDecay || 1) * dt);
    if (this.needs.health <= 0) this.die();
  }

  updateEnemies(dt) {
    for (const entity of this.entities) {
      if (entity.removed || entity.kind !== 'enemy' || entity.dead) continue;
      const data = entity.data;
      const dx = this.player.x - entity.root.position.x;
      const dz = this.player.z - entity.root.position.z;
      const distance = Math.hypot(dx, dz);
      const detect = Number(data.detectDistance || 8);
      let speed = 0;
      let destinationX = 0;
      let destinationZ = 0;
      if (entity.aiType === 'aggressive' && distance < detect) {
        if (distance > Number(data.attackDistance || 1.5) + 0.35) {
          speed = Number(data.runSpeed || 2.2);
          destinationX = dx / Math.max(distance, 0.01);
          destinationZ = dz / Math.max(distance, 0.01);
        } else if (this.worldElapsed >= entity.attackAt && !this.paused) {
          entity.attackAt = this.worldElapsed + Number(data.attackRate || 1.2);
          this.takePlayerDamage(Number(data.damage || 4));
        }
      } else if (entity.aiType === 'scared' && distance < Number(data.safeDistance || detect + 4)) {
        speed = Number(data.runSpeed || 3.2);
        destinationX = -dx / Math.max(distance, 0.01);
        destinationZ = -dz / Math.max(distance, 0.01);
      } else {
        entity.stateTimer -= dt;
        if (entity.stateTimer <= 0) {
          entity.stateTimer = 1.5 + Math.random() * 3;
          entity.wanderAngle += (Math.random() - 0.5) * 2.4;
        }
        if (distance > 3) {
          speed = Number(data.walkSpeed || 1) * 0.45;
          destinationX = Math.sin(entity.wanderAngle);
          destinationZ = Math.cos(entity.wanderAngle);
        }
      }
      if (speed > 0 && !this.paused && !this.activePanel) {
        entity.root.position.x += destinationX * speed * dt;
        entity.root.position.z += destinationZ * speed * dt;
        entity.root.rotation.y = Math.atan2(destinationX, destinationZ);
      }
    }
  }

  updateTarget() {
    if (!this.gameRunning || this.paused || this.activePanel || !this.aimMeshes.length) {
      this.currentTarget = null;
      this.refreshTargetUI();
      return;
    }
    this.scene.updateMatrixWorld(true);
    this.raycaster.setFromCamera(LOOK_CENTER, this.camera);
    this.raycaster.far = 5.3;
    const hits = this.raycaster.intersectObjects(this.aimMeshes, false);
    this.currentTarget = null;
    for (const hit of hits) {
      const entity = hit.object.userData.entity;
      if (!entity || entity.removed) continue;
      if (hit.distance > 5.2) continue;
      if (['pickup', 'building'].includes(entity.kind) || ['tree', 'cactus', 'stone', 'iron', 'enemy'].includes(entity.kind)) {
        this.currentTarget = { entity, distance: hit.distance, point: hit.point, normal: hit.face?.normal || WORLD_UP };
        break;
      }
    }
    this.refreshTargetUI();
  }

  refreshTargetUI() {
    const target = this.currentTarget?.entity;
    const isInteractable = target && (target.kind === 'pickup' || (target.kind === 'building' && ['craft-table', 'bed'].includes(target.buildingKey || '')));
    setActive('#interact-button', Boolean(isInteractable && this.gameRunning && !this.paused && !this.activePanel));
    setActive('#target-prompt', Boolean(isInteractable && this.gameRunning && !this.paused && !this.activePanel));
    if (isInteractable) {
      if (target.kind === 'pickup') {
        const item = this.items.get(target.item);
        setText('#target-name', `PICK UP · ${item?.name || target.item || 'ITEM'}`);
      } else if (target.buildingKey === 'craft-table') setText('#target-name', 'CRAFT');
      else setText('#target-name', 'SLEEP');
    }
    const equipped = this.equippedKey ? this.items.get(this.equippedKey) : null;
    const canAttack = this.gameRunning && !this.paused && !this.activePanel && Boolean(equipped);
    setActive('#attack-button', canAttack);
    setText('#attack-label', this.placement ? 'PLACE' : 'ATTACK');
    setActive('#rotate-button', Boolean(this.placement && canAttack));
    setActive('#build-toggle', Boolean(this.gameRunning && !this.paused && this.equippedKey === 'building-kit' && !this.activePanel));
    setText('#equipped-label', equipped?.name?.toUpperCase() || 'HANDS');
  }

  interact() {
    if (!this.gameRunning || this.paused || this.activePanel) return;
    this.updateTarget();
    const target = this.currentTarget?.entity;
    if (!target) return;
    if (target.kind === 'pickup') {
      this.pickup(target);
      return;
    }
    if (target.kind === 'building' && target.buildingKey === 'craft-table') {
      this.openPanel('crafting');
      return;
    }
    if (target.kind === 'building' && target.buildingKey === 'bed') {
      const night = this.dayClock >= 0.7 || this.dayClock < 0.1;
      if (night) this.openPanel('sleep');
      else this.toast('The bed can only be used at night.');
    }
  }

  attack() {
    if (!this.gameRunning || this.paused || this.activePanel) return;
    if (this.placement) { this.placeBuilding(); return; }
    const item = this.items.get(this.equippedKey);
    if (!item) return;
    if (this.equippedKey === 'building-kit') { this.toggleBuildMenu(); return; }
    const now = this.worldElapsed;
    const attackRate = Number(item.tool?.attackRate || 1);
    if (now < this.nextAttackAt) return;
    this.nextAttackAt = now + attackRate;
    this.updateTarget();
    const target = this.currentTarget;
    if (!target) { this.swingTool(); return; }
    const entity = target.entity;
    const tool = item.tool || {};
    const range = Math.max(1.65, Number(tool.attackDistance || 1) + 0.4);
    if (target.distance > range) { this.swingTool(); return; }
    this.swingTool();

    if (tool.doesGatherResources && (entity.kind === 'tree' || entity.kind === 'cactus') && this.equippedKey === 'axe') {
      this.gatherTree(entity);
      return;
    }
    if (tool.doesGatherResources && (entity.kind === 'stone' || entity.kind === 'iron') && this.equippedKey === 'pickaxe') {
      this.gatherRock(entity);
      return;
    }
    if (tool.doesDealDamage && entity.kind === 'enemy') {
      this.damageEnemy(entity, Number(tool.damage || 10));
    }
  }

  swingTool() {
    const chip = $('.equipped-chip');
    if (!chip) return;
    chip.classList.remove('swing');
    void chip.offsetWidth;
    chip.classList.add('swing');
    setTimeout(() => chip.classList.remove('swing'), 170);
  }

  gatherTree(entity) {
    let gained = 0;
    const amount = Math.max(1, Number(entity.data.quantityPerHit || 1));
    for (let i = 0; i < amount; i++) {
      if (entity.capacity1 > 0 && entity.item1) {
        this.addItem(entity.item1);
        entity.capacity1 -= 1;
        gained += 1;
      }
      if (entity.capacity2 > 0 && entity.item2) {
        this.addItem(entity.item2);
        entity.capacity2 -= 1;
        gained += 1;
      }
    }
    if (gained) this.toast(`Harvested ${gained} item${gained === 1 ? '' : 's'}.`);
    if (entity.capacity1 <= 0 && entity.capacity2 <= 0) this.removeEntity(entity);
  }

  gatherRock(entity) {
    if (entity.capacity <= 0) entity.capacity = Number(entity.data.capacity || 8);
    const amount = Math.max(1, Number(entity.data.quantityPerHit || 1));
    let gained = 0;
    for (let i = 0; i < amount && entity.capacity > 0; i++) {
      if (entity.item1) this.addItem(entity.item1);
      entity.capacity -= 1;
      gained += 1;
    }
    if (gained) this.toast(`+${gained} ${entity.item1 || 'resource'}`);
    if (entity.capacity <= 0) this.removeEntity(entity);
  }

  damageEnemy(entity, damage) {
    entity.health = Math.max(0, entity.health - Math.max(1, damage));
    entity.root.scale.multiplyScalar(0.96);
    setTimeout(() => { if (!entity.removed && entity.root.scale.x > 0) entity.root.scale.multiplyScalar(1.0417); }, 120);
    if (entity.health > 0) {
      this.toast(`Hit · ${Math.round(entity.health)} health left`);
      return;
    }
    entity.dead = true;
    for (const key of entity.drops) this.spawnPickup(key, entity.root.position.clone().add(new THREE.Vector3((Math.random() - 0.5) * 0.7, 0.35, (Math.random() - 0.5) * 0.7)));
    this.removeEntity(entity);
    this.toast('Threat defeated.');
  }

  takePlayerDamage(amount) {
    if (!this.gameRunning || this.paused || this.needs.health <= 0) return;
    this.needs.health = Math.max(0, this.needs.health - amount);
    const flash = $('#screen-flash');
    flash?.classList.add('show');
    setTimeout(() => flash?.classList.remove('show'), 150);
    this.updateHud(true);
    this.toast(`-${amount} health`);
    if (this.needs.health <= 0) this.die();
  }

  die() {
    if (this.needs.health > 0 || this.paused) return;
    this.paused = true;
    this.gameRunning = false;
    this.closePanel(true);
    setActive('#modal-layer', true);
    setActive('#death-panel', true);
  }

  pickup(entity) {
    if (!entity.item || !this.items.has(entity.item)) {
      this.toast('This object cannot be carried.');
      return;
    }
    const name = this.items.get(entity.item).name;
    this.addItem(entity.item);
    this.removeEntity(entity);
    this.toast(`${name} collected.`);
    this.refreshInventory();
  }

  addItem(key, quantity = 1) {
    const item = this.items.get(key);
    if (!item) return false;
    let remaining = quantity;
    if (item.canStack) {
      for (const slot of this.inventory) {
        if (slot?.key !== key || slot.quantity >= (item.maxStack || 99)) continue;
        const add = Math.min(remaining, (item.maxStack || 99) - slot.quantity);
        slot.quantity += add;
        remaining -= add;
        if (remaining <= 0) break;
      }
    }
    while (remaining > 0) {
      const empty = this.inventory.findIndex((slot) => !slot);
      if (empty < 0) {
        this.spawnPickup(key, new THREE.Vector3(this.player.x, this.player.y + 0.5, this.player.z).add(this.currentForward().multiplyScalar(1.15)));
        this.toast('Inventory full — the item was dropped.');
        return false;
      }
      const count = item.canStack ? Math.min(remaining, item.maxStack || 99) : 1;
      this.inventory[empty] = { key, quantity: count };
      remaining -= count;
    }
    this.refreshInventory();
    return true;
  }

  removeInventoryItem(key, quantity = 1) {
    let remaining = quantity;
    for (let i = 0; i < this.inventory.length && remaining > 0; i++) {
      const slot = this.inventory[i];
      if (!slot || slot.key !== key) continue;
      const remove = Math.min(slot.quantity, remaining);
      slot.quantity -= remove;
      remaining -= remove;
      if (slot.quantity <= 0) {
        this.inventory[i] = null;
        if (this.selectedSlot === i) this.selectedSlot = -1;
      }
    }
    return remaining === 0;
  }

  hasItems(costs) {
    return costs.every((cost) => this.inventory.reduce((sum, slot) => sum + (slot?.key === cost.item ? slot.quantity : 0), 0) >= cost.quantity);
  }

  consumeCosts(costs) {
    if (!this.hasItems(costs)) return false;
    for (const cost of costs) this.removeInventoryItem(cost.item, cost.quantity);
    this.refreshInventory();
    return true;
  }

  spawnPickup(key, position) {
    const item = this.items.get(key);
    if (!item) return null;
    const instance = {
      id: `drop-${Date.now()}-${Math.random()}`,
      name: item.name,
      kind: 'pickup',
      item: key,
      model: item.dropPrefab || null,
      material: item.dropMaterial || {},
      position: [position.x, position.y, position.z],
      rotation: [0, Math.sin(Math.random() * TAU / 2), 0, Math.cos(Math.random() * TAU / 2)],
      scale: [1, 1, 1],
      data: {},
    };
    this.createEntity(instance, { dynamic: true }).catch((error) => console.warn('Dropped item model failed', error));
    return instance;
  }

  removeEntity(entity) {
    if (!entity || entity.removed) return;
    entity.removed = true;
    entity.root.removeFromParent();
    this.aimMeshes = this.aimMeshes.filter((mesh) => mesh.userData.entity !== entity);
    this.groundMeshes = this.groundMeshes.filter((mesh) => mesh.userData.entity !== entity);
    if (entity.mixer) this.mixers = this.mixers.filter((mixer) => mixer !== entity.mixer);
    if (this.currentTarget?.entity === entity) this.currentTarget = null;
  }

  refreshInventory() {
    const grid = $('#inventory-grid');
    if (!grid) return;
    grid.replaceChildren();
    for (let index = 0; index < 16; index++) {
      const slot = this.inventory[index] || null;
      const button = document.createElement('button');
      button.type = 'button';
      button.className = `inventory-slot${slot ? '' : ' empty'}${index === this.selectedSlot ? ' selected' : ''}`;
      button.setAttribute('aria-label', slot ? `${this.items.get(slot.key)?.name || slot.key}, ${slot.quantity}` : 'Empty slot');
      if (slot) {
        const item = this.items.get(slot.key);
        if (item?.icon) {
          const icon = document.createElement('img');
          icon.src = assetUrl(item.icon);
          icon.alt = '';
          button.append(icon);
        } else {
          const label = document.createElement('span');
          label.className = 'slot-name';
          label.textContent = item?.name || slot.key;
          button.append(label);
        }
        if (slot.quantity > 1) {
          const count = document.createElement('span');
          count.className = 'slot-count';
          count.textContent = String(slot.quantity);
          button.append(count);
        }
      }
      button.addEventListener('click', () => {
        if (!this.inventory[index]) return;
        this.selectedSlot = index;
        this.renderSelectedItem();
        this.refreshInventory();
      });
      grid.append(button);
    }
    this.renderSelectedItem();
    this.refreshRecipesIfOpen();
  }

  renderSelectedItem() {
    const selected = this.inventory[this.selectedSlot];
    const item = selected ? this.items.get(selected.key) : null;
    const icon = $('.detail-icon');
    if (icon) {
      icon.replaceChildren();
      if (item?.icon) {
        const image = document.createElement('img');
        image.src = assetUrl(item.icon);
        image.alt = '';
        image.style.width = '30px';
        image.style.height = '30px';
        image.style.objectFit = 'contain';
        icon.append(image);
      } else icon.textContent = item ? '◈' : '◈';
    }
    setText('#detail-name', item?.name || 'Select an item');
    setText('#detail-description', item?.description || 'Your carried resources and equipment appear here.');
    const statNames = ['Hunger', 'Thirst', 'Health', 'Sleep'];
    const stats = item?.consumables?.map((value) => `${statNames[value.type] || 'Need'} +${value.value}`).join(' · ') || '';
    setText('#detail-stats', stats);
    setActive('#equip-item', Boolean(item?.type === 1 && this.equippedKey !== item.key));
    setActive('#use-item', Boolean(item?.type === 2));
    setActive('#drop-item', Boolean(item));
    const equipButton = $('#equip-item');
    if (equipButton) equipButton.textContent = item?.key === 'building-kit' ? 'EQUIP KIT' : 'EQUIP';
  }

  equipSelected() {
    const selected = this.inventory[this.selectedSlot];
    if (!selected) return;
    const item = this.items.get(selected.key);
    if (!item || item.type !== 1) return;
    this.equippedKey = item.key;
    this.refreshInventory();
    this.refreshTargetUI();
    this.toast(`${item.name} equipped.`);
  }

  useSelected() {
    const selected = this.inventory[this.selectedSlot];
    if (!selected) return;
    const item = this.items.get(selected.key);
    if (!item || item.type !== 2) return;
    const needs = ['hunger', 'thirst', 'health', 'sleep'];
    for (const stat of item.consumables || []) {
      const key = needs[stat.type];
      if (key && key in this.needs) this.needs[key] = Math.min(this.maxNeeds[key], this.needs[key] + stat.value);
    }
    this.removeInventoryItem(item.key, 1);
    this.refreshInventory();
    this.toast(`${item.name} used.`);
    this.updateHud(true);
  }

  dropSelected() {
    const selected = this.inventory[this.selectedSlot];
    if (!selected) return;
    const item = this.items.get(selected.key);
    const key = selected.key;
    this.removeInventoryItem(key, 1);
    if (this.equippedKey === key) this.equippedKey = null;
    const position = this.player.clone().add(this.currentForward().multiplyScalar(1.25));
    this.spawnPickup(key, position.add(new THREE.Vector3(0, 0.25, 0)));
    this.refreshInventory();
    this.toast(`${item?.name || key} dropped.`);
    this.refreshTargetUI();
  }

  renderRecipes() {
    const list = $('#crafting-list');
    if (!list) return;
    list.replaceChildren();
    for (const recipe of this.recipes) {
      const card = this.recipeCard(recipe, () => {
        if (!this.consumeCosts(recipe.cost)) return;
        this.addItem(recipe.item);
        const item = this.items.get(recipe.item);
        this.toast(`${item?.name || recipe.name} crafted.`);
        this.renderRecipes();
      });
      list.append(card);
    }
  }

  renderBuildings() {
    const list = $('#building-list');
    if (!list) return;
    list.replaceChildren();
    for (const building of this.buildings) {
      const card = this.recipeCard(building, () => {
        if (!this.hasItems(building.cost)) return;
        this.closePanel();
        this.beginPlacement(building);
      });
      list.append(card);
    }
  }

  recipeCard(recipe, onClick) {
    const card = document.createElement('div');
    card.className = 'recipe-card';
    const info = document.createElement('div');
    const name = document.createElement('h3');
    name.textContent = recipe.name;
    const cost = document.createElement('div');
    cost.className = 'recipe-cost';
    const enough = this.hasItems(recipe.cost || []);
    for (const entry of recipe.cost || []) {
      const label = this.items.get(entry.item)?.name || entry.item;
      const count = this.inventory.reduce((sum, slot) => sum + (slot?.key === entry.item ? slot.quantity : 0), 0);
      const span = document.createElement('span');
      span.className = count < entry.quantity ? 'missing' : '';
      span.textContent = `${label} ${count}/${entry.quantity}`;
      cost.append(span, document.createTextNode('   '));
    }
    info.append(name, cost);
    const button = document.createElement('button');
    button.type = 'button';
    button.textContent = recipe.model !== undefined ? 'SELECT' : 'CRAFT';
    button.disabled = !enough || (recipe.model !== undefined && !recipe.model);
    button.addEventListener('click', onClick);
    card.append(info, button);
    return card;
  }

  refreshRecipesIfOpen() {
    if (this.activePanel === 'crafting') this.renderRecipes();
    if (this.activePanel === 'building') this.renderBuildings();
  }

  beginPlacement(building) {
    this.removePlacement();
    if (!building.model) { this.toast(`${building.name} mesh is unavailable.`); return; }
    const ghostInstance = {
      kind: 'building', model: building.previewModel || building.model,
      material: building.previewMaterial || building.material,
      position: [0, -50, 0], rotation: [0, 0, 0, 1], scale: [1, 1, 1],
    };
    this.renderable(ghostInstance.model, ghostInstance.material, 'building').then((render) => {
      if (!this.gameRunning) return;
      const ghost = render.root;
      ghost.name = `Preview · ${building.name}`;
      ghost.traverse((object) => {
        if (!object.isMesh) return;
        const source = Array.isArray(object.material) ? object.material : [object.material];
        const ghostMaterials = source.map((material) => {
          const clone = material.clone();
          clone.transparent = true;
          clone.opacity = 0.48;
          clone.depthWrite = false;
          clone.color.lerp(new THREE.Color(0x8be3c2), 0.55);
          clone.needsUpdate = true;
          return clone;
        });
        object.material = Array.isArray(object.material) ? ghostMaterials : ghostMaterials[0];
      });
      this.dynamicGroup.add(ghost);
      this.placement = { building, ghost, rotationY: 0, canPlace: false, position: new THREE.Vector3() };
      this.refreshTargetUI();
      this.toast('Aim at clear ground within five metres.');
    }).catch((error) => {
      console.warn('Building preview could not be loaded', error);
      this.toast('This blueprint preview could not be loaded.');
    });
  }

  updatePlacement() {
    if (!this.placement || this.activePanel || this.paused) return;
    this.scene.updateMatrixWorld(true);
    this.raycaster.setFromCamera(LOOK_CENTER, this.camera);
    this.raycaster.far = 5;
    const hits = this.raycaster.intersectObjects(this.groundMeshes, false);
    const hit = hits[0];
    if (!hit || hit.distance > 5) {
      this.placement.canPlace = false;
      this.placement.ghost.visible = false;
      return;
    }
    this.placement.ghost.visible = true;
    this.placement.position.copy(hit.point);
    this.placement.ghost.position.copy(hit.point);
    const align = new THREE.Quaternion().setFromUnitVectors(WORLD_UP, hit.face?.normal?.clone().transformDirection(hit.object.matrixWorld) || WORLD_UP);
    const turn = new THREE.Quaternion().setFromAxisAngle(WORLD_UP, this.placement.rotationY);
    this.placement.ghost.quaternion.copy(align).multiply(turn);
    const blocked = this.entities.some((entity) => !entity.removed && entity.kind !== 'terrain' && entity.kind !== 'water'
      && Math.hypot(entity.root.position.x - hit.point.x, entity.root.position.z - hit.point.z) < entity.radius + 1.1);
    this.placement.canPlace = !blocked;
    this.placement.ghost.traverse((object) => {
      if (!object.isMesh) return;
      const materials = Array.isArray(object.material) ? object.material : [object.material];
      for (const material of materials) material.color.set(blocked ? 0xff7676 : 0x8be3c2);
    });
  }

  rotatePlacement() {
    if (!this.placement) return;
    this.placement.rotationY = (this.placement.rotationY + Math.PI / 2) % TAU;
  }

  placeBuilding() {
    if (!this.placement || !this.placement.canPlace) { this.toast('The placement spot is blocked.'); return; }
    const placement = this.placement;
    if (!this.consumeCosts(placement.building.cost)) { this.toast('Not enough resources.'); this.removePlacement(); return; }
    const pos = placement.position.clone();
    const rotation = placement.ghost.quaternion.clone();
    this.removePlacement();
    const instance = {
      id: `built-${Date.now()}`,
      name: placement.building.name,
      prefab: placement.building.source,
      kind: 'building',
      item: placement.building.key,
      model: placement.building.model,
      material: placement.building.material || {},
      position: [pos.x, pos.y, pos.z],
      rotation: [rotation.x, rotation.y, rotation.z, rotation.w],
      scale: [1, 1, 1],
      data: {},
    };
    this.createEntity(instance, { dynamic: true, building: placement.building }).then(() => {
      this.toast(`${placement.building.name} placed.`);
    }).catch((error) => console.warn('Building placement failed', error));
  }

  removePlacement() {
    if (this.placement?.ghost) this.placement.ghost.removeFromParent();
    this.placement = null;
    this.refreshTargetUI();
  }

  sleepUntilMorning() {
    if (this.activePanel !== 'sleep') return;
    this.dayClock = 0.25;
    this.needs.sleep = this.maxNeeds.sleep;
    this.closePanel();
    this.updateEnvironment(this.dayClock);
    this.updateHud(true);
    this.toast('You wake with the sunrise.');
  }

  updateHud(force = false) {
    const now = performance.now();
    if (!force && now - this.lastHudRefresh < 120) return;
    this.lastHudRefresh = now;
    for (const key of ['health', 'hunger', 'thirst', 'sleep']) {
      const value = this.needs[key];
      const max = this.maxNeeds[key] || 100;
      const fill = $(`#${key}-fill`);
      if (fill) fill.style.width = `${clamp(value / max * 100, 0, 100)}%`;
      setText(`#${key}-value`, Math.round(value));
    }
    const hour = Math.floor(this.dayClock * 24) % 24;
    const minute = Math.floor((this.dayClock * 24 * 60) % 60 / 5) * 5;
    const time = `${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}`;
    setText('#clock-label', `DAY ${this.dayNumber} · ${time}`);
    this.refreshTargetUI();
  }

  toast(message) {
    const node = $('#toast');
    if (!node) return;
    node.textContent = message;
    node.classList.remove('hidden');
    clearTimeout(this.toastTimer);
    this.toastTimer = setTimeout(() => node.classList.add('hidden'), 2200);
  }

  update(dt) {
    if (this.gameRunning && !this.paused) {
      this.updateDayNight(dt);
      this.updateNeeds(dt);
      this.updatePlayer(dt);
      this.updateEnemies(dt);
      for (const mixer of this.mixers) mixer.update(dt);
      this.updatePlacement();
      this.updateTarget();
    } else {
      this.updateCamera();
    }
    this.updateHud();
    this.renderer.render(this.scene, this.camera);
  }

  frame(now) {
    const dt = clamp((now - this.lastFrame) / 1000, 0, 0.05);
    this.lastFrame = now;
    this.update(dt);
  }
}

export async function bootGame() {
  const [sceneData, items, recipes, buildings, models] = await Promise.all([
    fetch(assetUrl('scene.json')).then((response) => { if (!response.ok) throw new Error('scene.json missing'); return response.json(); }),
    fetch(assetUrl('items.json')).then((response) => response.json()),
    fetch(assetUrl('recipes.json')).then((response) => response.json()),
    fetch(assetUrl('buildings.json')).then((response) => response.json()),
    fetch(assetUrl('models.json')).then((response) => response.json()),
  ]);
  const game = new SurvivalGame({ sceneData, items, recipes, buildings, models });
  game.setLoadingProgress(4, 'Reading the original scene and recipes…');
  await game.preloadModels();
  await game.resetWorld();
  game.setLoadingProgress(100, 'Ready');
  game.createMenuView();
  setActive('#loading-screen', false);
  setActive('#menu-screen', true);
  game.renderer.setAnimationLoop((time) => game.frame(time));
  return game;
}
