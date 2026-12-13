import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { MTLLoader } from 'three/addons/loaders/MTLLoader.js';
import { OBJLoader } from 'three/addons/loaders/OBJLoader.js';
import { clone as cloneSkinned } from 'three/addons/utils/SkeletonUtils.js';

const GAME_BASE = new URL('./game/', document.baseURI);
const LOOK_CENTER = new THREE.Vector2(0, 0);
const WORLD_UP = new THREE.Vector3(0, 1, 0);
const TAU = Math.PI * 2;
const SUIT_STORAGE_KEY = 'astronaut.flight-suit';
const SUITS = [
  { name: 'ARCTIC', suit: 0xeaf3f4, accent: 0x36c9da, secondary: 0xa7c4cc, dark: 0x273e50, visor: 0x0d2636, glove: 0xd6e6e9, glow: 0x63f5ec },
  { name: 'MARS', suit: 0xe9ded0, accent: 0xf06e4b, secondary: 0xb9805f, dark: 0x352e32, visor: 0x122a3b, glove: 0xd9c9ba, glow: 0xffb574 },
  { name: 'AURORA', suit: 0xd7dfe8, accent: 0x8e78f4, secondary: 0x70bfb8, dark: 0x272d46, visor: 0x11233b, glove: 0xc2cad7, glow: 0x99ffd3 },
  { name: 'ECLIPSE', suit: 0xa9b8c1, accent: 0xffbc49, secondary: 0x60717e, dark: 0x1f2b37, visor: 0x0b1c2a, glove: 0x909ea6, glow: 0xffe16b },
  { name: 'SOLARIS', suit: 0xefe6d0, accent: 0xe5b84f, secondary: 0xc2ab75, dark: 0x373629, visor: 0x17283a, glove: 0xdccfae, glow: 0xffe28b },
];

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
    this.scene.background = new THREE.Color('#030713');
    this.scene.fog = new THREE.Fog('#10243a', 165, 760);
    this.camera = new THREE.PerspectiveCamera(70, 1, 0.08, 2400);
    this.camera.rotation.order = 'YXZ';
    this.camera.position.set(0, 1.8, 0);
    let storedSuit = 0;
    try { storedSuit = Number(window.localStorage.getItem(SUIT_STORAGE_KEY) || 0); } catch (_) { /* Storage may be disabled in private WebViews. */ }
    this.suitIndex = clamp(Number.isFinite(storedSuit) ? Math.trunc(storedSuit) : 0, 0, SUITS.length - 1);
    this.suitMeshes = [];
    this.suitMotionTime = 0;
    this.planetDirection = new THREE.Vector3(0, 0.16, 1).normalize();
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
    this.sceneRoot.name = 'Aster-9 exported terrain and survival world';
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
    this.scene.add(this.camera);
    this.createSpaceBackdrop();
    this.createAstronautRig();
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
    this.hemisphere = new THREE.HemisphereLight(0xb9dcff, 0x263447, 1.45);
    this.scene.add(this.hemisphere);
    this.sun = new THREE.DirectionalLight(0xd2e8ff, 1.8);
    this.sun.position.set(80, 140, -30);
    this.scene.add(this.sun);
    this.moonLight = new THREE.DirectionalLight(0x7aa9e8, 0.34);
    this.moonLight.position.set(-60, 90, 40);
    this.scene.add(this.moonLight);
  }

  createSpaceBackdrop() {
    let seed = 0xa57a2026;
    const random = () => {
      seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
      return seed / 4294967296;
    };
    const positions = [];
    const colors = [];
    const starTints = [new THREE.Color(0xddeeff), new THREE.Color(0x8fe9ff), new THREE.Color(0xffe7c4)];
    for (let i = 0; i < 1250; i++) {
      const y = random() * 2 - 1;
      const angle = random() * TAU;
      const radius = Math.sqrt(Math.max(0, 1 - y * y)) * (1850 + random() * 250);
      positions.push(Math.cos(angle) * radius, y * (1850 + random() * 250), Math.sin(angle) * radius);
      const tint = starTints[Math.floor(random() * starTints.length)].clone().multiplyScalar(0.58 + random() * 0.42);
      colors.push(tint.r, tint.g, tint.b);
    }
    const starGeometry = new THREE.BufferGeometry();
    starGeometry.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3));
    starGeometry.setAttribute('color', new THREE.Float32BufferAttribute(colors, 3));
    const starMaterial = new THREE.PointsMaterial({
      size: 1.35,
      sizeAttenuation: false,
      vertexColors: true,
      transparent: true,
      opacity: 0.92,
      depthWrite: false,
      fog: false,
    });
    this.starField = new THREE.Points(starGeometry, starMaterial);
    this.starField.name = 'Aster-9 starfield';
    this.starField.frustumCulled = false;
    this.starField.renderOrder = -20;
    this.scene.add(this.starField);

    this.planetVisual = new THREE.Group();
    this.planetVisual.name = 'Ringed moon over Aster-9';
    const planet = new THREE.Mesh(
      new THREE.SphereGeometry(76, 36, 24),
      new THREE.MeshStandardMaterial({
        color: 0x8795b9,
        roughness: 0.94,
        metalness: 0.02,
        emissive: 0x172341,
        emissiveIntensity: 0.38,
        fog: false,
      }),
    );
    planet.scale.set(1.08, 0.91, 1);
    planet.name = 'Distant ringed moon';
    this.planetVisual.add(planet);
    const ringMaterial = new THREE.MeshBasicMaterial({
      color: 0x74cde4,
      transparent: true,
      opacity: 0.42,
      side: THREE.DoubleSide,
      depthWrite: false,
      fog: false,
    });
    const outerRing = new THREE.Mesh(new THREE.TorusGeometry(103, 1.5, 8, 96), ringMaterial);
    outerRing.rotation.x = Math.PI * 0.36;
    outerRing.rotation.y = Math.PI * 0.08;
    this.planetVisual.add(outerRing);
    const innerRing = new THREE.Mesh(
      new THREE.TorusGeometry(88, 0.8, 6, 96),
      new THREE.MeshBasicMaterial({ color: 0xd4c7a7, transparent: true, opacity: 0.34, side: THREE.DoubleSide, depthWrite: false, fog: false }),
    );
    innerRing.rotation.copy(outerRing.rotation);
    this.planetVisual.add(innerRing);
    this.scene.add(this.planetVisual);
  }

  makeAstronautPart(parent, role, geometry, position, scale = [1, 1, 1], rotation = [0, 0, 0]) {
    const palette = SUITS[this.suitIndex];
    const color = palette[role] ?? palette.suit;
    const isVisor = role === 'visor';
    const isGlow = role === 'glow';
    const material = new THREE.MeshStandardMaterial({
      color,
      roughness: isVisor ? 0.18 : 0.7,
      metalness: isVisor ? 0.7 : (role === 'accent' ? 0.28 : 0.1),
      emissive: isGlow ? palette.glow : (isVisor ? palette.visor : 0x000000),
      emissiveIntensity: isGlow ? 1.05 : (isVisor ? 0.12 : 0),
    });
    const mesh = new THREE.Mesh(geometry, material);
    mesh.position.set(position[0], position[1], position[2]);
    mesh.scale.set(scale[0], scale[1], scale[2]);
    mesh.rotation.set(rotation[0], rotation[1], rotation[2]);
    mesh.castShadow = false;
    mesh.receiveShadow = false;
    mesh.frustumCulled = false;
    mesh.renderOrder = 20;
    mesh.userData.suitRole = role;
    parent.add(mesh);
    this.suitMeshes.push(mesh);
    return mesh;
  }

  createAstronautRig() {
    this.firstPersonRig = new THREE.Group();
    this.firstPersonRig.name = 'First-person EVA suit arms';
    this.camera.add(this.firstPersonRig);
    this.firstPersonRig.visible = false;

    for (const side of [-1, 1]) {
      const arm = this.makeAstronautPart(this.firstPersonRig, 'suit', new THREE.CapsuleGeometry(0.105, 0.43, 4, 10),
        [side * 0.39, -0.61, -0.82], [1.12, 1.02, 1.08], [0, 0, side * -0.33]);
      arm.name = side < 0 ? 'Left EVA sleeve' : 'Right EVA sleeve';
      this.makeAstronautPart(this.firstPersonRig, 'secondary', new THREE.SphereGeometry(0.13, 14, 10),
        [side * 0.42, -0.46, -0.83], [1.18, 0.8, 0.92]);
      const cuff = this.makeAstronautPart(this.firstPersonRig, 'dark', new THREE.CylinderGeometry(0.115, 0.105, 0.14, 16),
        [side * 0.25, -0.35, -0.98], [1, 1, 1], [0, 0, side * 0.22]);
      cuff.name = 'Pressure-seal wrist cuff';
      const cuffBand = this.makeAstronautPart(this.firstPersonRig, 'accent', new THREE.TorusGeometry(0.108, 0.016, 6, 20),
        [side * 0.25, -0.35, -0.98], [1, 1, 1], [Math.PI / 2, 0, side * 0.22]);
      cuffBand.name = 'Cyan wrist indicator';
      this.makeAstronautPart(this.firstPersonRig, 'glove', new THREE.SphereGeometry(0.13, 16, 12),
        [side * 0.21, -0.44, -1.06], [1.05, 0.82, 1.1]);
      this.makeAstronautPart(this.firstPersonRig, 'secondary', new THREE.BoxGeometry(0.12, 0.035, 0.025),
        [side * 0.21, -0.39, -1.16], [1, 1, 1], [0, 0, side * -0.08]);
    }

    this.menuPreview = new THREE.Group();
    this.menuPreview.name = 'Selected astronaut suit preview';
    this.camera.add(this.menuPreview);
    this.menuPreview.position.set(1.42, -1.01, -4.05);
    this.menuPreview.scale.setScalar(0.82);
    this.makeAstronautPart(this.menuPreview, 'dark', new THREE.BoxGeometry(0.42, 0.58, 0.25),
      [0, 1.04, -0.31]);
    this.makeAstronautPart(this.menuPreview, 'glow', new THREE.BoxGeometry(0.16, 0.07, 0.025),
      [0, 1.04, -0.45]);
    for (const side of [-1, 1]) {
      this.makeAstronautPart(this.menuPreview, 'secondary', new THREE.CylinderGeometry(0.075, 0.075, 0.42, 12),
        [side * 0.25, 1.12, -0.26]);
    }
    this.makeAstronautPart(this.menuPreview, 'suit', new THREE.CapsuleGeometry(0.28, 0.48, 4, 16), [0, 1.01, 0]);
    this.makeAstronautPart(this.menuPreview, 'dark', new THREE.CylinderGeometry(0.28, 0.28, 0.12, 20), [0, 0.68, 0]);
    this.makeAstronautPart(this.menuPreview, 'accent', new THREE.BoxGeometry(0.25, 0.23, 0.065), [0, 1.08, 0.26]);
    this.makeAstronautPart(this.menuPreview, 'dark', new THREE.BoxGeometry(0.19, 0.13, 0.04), [0, 1.1, 0.31]);
    this.makeAstronautPart(this.menuPreview, 'visor', new THREE.SphereGeometry(0.25, 20, 16),
      [0, 1.1, 0.34], [1.02, 0.56, 0.48]);
    this.makeAstronautPart(this.menuPreview, 'glow', new THREE.BoxGeometry(0.11, 0.018, 0.012),
      [-0.09, 1.18, 0.455], [1, 1, 1], [0, 0, -0.23]);
    this.makeAstronautPart(this.menuPreview, 'secondary', new THREE.CylinderGeometry(0.29, 0.31, 0.09, 20), [0, 1.4, 0]);
    this.makeAstronautPart(this.menuPreview, 'suit', new THREE.SphereGeometry(0.35, 22, 18),
      [0, 1.72, 0], [1, 1.03, 0.93]);
    this.makeAstronautPart(this.menuPreview, 'accent', new THREE.SphereGeometry(0.285, 22, 16),
      [0, 1.71, 0.2], [1, 0.62, 0.44]);
    this.makeAstronautPart(this.menuPreview, 'visor', new THREE.SphereGeometry(0.255, 22, 16),
      [0, 1.71, 0.245], [1, 0.58, 0.4]);
    this.makeAstronautPart(this.menuPreview, 'glow', new THREE.SphereGeometry(0.027, 10, 8),
      [-0.2, 2.02, 0.05]);
    this.makeAstronautPart(this.menuPreview, 'glow', new THREE.SphereGeometry(0.027, 10, 8),
      [0.2, 2.02, 0.05]);

    for (const side of [-1, 1]) {
      const arm = this.makeAstronautPart(this.menuPreview, 'suit', new THREE.CapsuleGeometry(0.105, 0.38, 4, 12),
        [side * 0.39, 1.0, 0.02], [1, 1, 1], [0, 0, side * -0.18]);
      arm.name = side < 0 ? 'Preview left arm' : 'Preview right arm';
      this.makeAstronautPart(this.menuPreview, 'secondary', new THREE.SphereGeometry(0.14, 14, 10),
        [side * 0.34, 1.28, 0.02], [1.1, 0.9, 1]);
      this.makeAstronautPart(this.menuPreview, 'dark', new THREE.CylinderGeometry(0.105, 0.105, 0.1, 12),
        [side * 0.45, 0.72, 0.07]);
      this.makeAstronautPart(this.menuPreview, 'glove', new THREE.SphereGeometry(0.12, 14, 10),
        [side * 0.48, 0.59, 0.11], [1, 0.9, 1.05]);
      this.makeAstronautPart(this.menuPreview, 'suit', new THREE.CapsuleGeometry(0.12, 0.35, 4, 12),
        [side * 0.16, 0.34, 0], [1, 1, 1]);
      this.makeAstronautPart(this.menuPreview, 'dark', new THREE.BoxGeometry(0.23, 0.13, 0.34),
        [side * 0.16, 0.08, 0.04]);
      this.makeAstronautPart(this.menuPreview, 'accent', new THREE.BoxGeometry(0.19, 0.035, 0.055),
        [side * 0.16, 0.08, 0.21]);
    }
    const hologram = this.makeAstronautPart(this.menuPreview, 'glow', new THREE.TorusGeometry(0.58, 0.012, 6, 48),
      [0, 0.015, 0], [1, 1, 0.72], [Math.PI / 2, 0, 0]);
    hologram.name = 'Holographic suit pedestal';
    this.menuPreview.visible = true;
    this.applySuit(this.suitIndex);
  }

  applySuit(index) {
    this.suitIndex = clamp(Math.trunc(index), 0, SUITS.length - 1);
    const palette = SUITS[this.suitIndex];
    for (const mesh of this.suitMeshes) {
      const role = mesh.userData.suitRole;
      const color = palette[role] ?? palette.suit;
      mesh.material.color.setHex(color);
      if (mesh.material.emissive) {
        mesh.material.emissive.setHex(role === 'glow' ? palette.glow : (role === 'visor' ? palette.visor : 0x000000));
        mesh.material.emissiveIntensity = role === 'glow' ? 1.05 : (role === 'visor' ? 0.12 : 0);
      }
    }
  }

  selectSuit(index) {
    if (!Number.isFinite(index)) return;
    this.applySuit(index);
    try { window.localStorage.setItem(SUIT_STORAGE_KEY, String(this.suitIndex)); } catch (_) { /* Keep the choice for this session if storage is unavailable. */ }
    this.refreshSuitPicker();
  }

  refreshSuitPicker() {
    const selected = SUITS[this.suitIndex];
    document.querySelectorAll('[data-suit]').forEach((button) => {
      const active = Number(button.dataset.suit) === this.suitIndex;
      button.classList.toggle('selected', active);
      button.setAttribute('aria-pressed', String(active));
    });
    setText('#selected-suit-name', selected.name);
  }

  updateSpaceBackdrop() {
    if (this.starField) this.starField.position.copy(this.camera.position);
    if (this.planetVisual) {
      this.planetVisual.position.copy(this.camera.position).addScaledVector(this.planetDirection, 1740);
      this.planetVisual.lookAt(this.camera.position);
    }
  }

  updateAstronautMotion(dt) {
    this.suitMotionTime += dt;
    const moving = this.gameRunning && (this.moveInput.lengthSq() > 0.04 || ['w', 'a', 's', 'd', 'arrowup', 'arrowdown', 'arrowleft', 'arrowright'].some((key) => this.keys.has(key)));
    const intensity = moving ? 1 : 0.22;
    if (this.firstPersonRig) {
      this.firstPersonRig.position.y = Math.sin(this.suitMotionTime * (moving ? 10 : 1.8)) * (moving ? 0.018 : 0.004);
      this.firstPersonRig.rotation.z = Math.sin(this.suitMotionTime * (moving ? 5.1 : 1.1)) * (moving ? 0.012 : 0.002);
    }
    if (this.menuPreview) {
      this.menuPreview.rotation.y = Math.sin(this.suitMotionTime * 0.42) * 0.16;
      this.menuPreview.position.y = -1.01 + Math.sin(this.suitMotionTime * 1.35) * 0.018 * intensity;
    }
  }

  createWater() {
    const geometry = new THREE.PlaneGeometry(6000, 6000, 1, 1);
    const material = new THREE.MeshStandardMaterial({
      color: 0x102a45,
      roughness: 0.46,
      metalness: 0.03,
      transparent: true,
      opacity: 0.84,
      side: THREE.DoubleSide,
    });
    const sea = new THREE.Mesh(geometry, material);
    sea.name = 'Aster-9 dark-water horizon';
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
        this.setLoadingProgress(7 + finished / total * 80, `Loading exoplanet models… ${finished}/${total}`);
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
        if (!this.startedOnce) this.setLoadingProgress(88 + created / instances.length * 10, 'Staging the Aster-9 landing zone…');
      }
    }));
    this.updateCamera();
    this.snapPlayerToSourceTerrain();
    this.updateCamera();
    this.planetDirection.copy(this.currentForward()).addScaledVector(WORLD_UP, 0.16).normalize();
    this.updateSpaceBackdrop();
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
    // Keep the exported Unity landscape behind the flight briefing rather than using a stock image.
    this.firstPersonRig.visible = false;
    this.menuPreview.visible = true;
    this.updateCamera();
    this.updateEnvironment(0);
    this.updateSpaceBackdrop();
  }

  bindUI() {
    $('#new-game')?.addEventListener('click', () => this.startNewGame());
    document.querySelectorAll('[data-suit]').forEach((button) => {
      button.addEventListener('click', () => this.selectSuit(Number(button.dataset.suit)));
    });
    this.refreshSuitPicker();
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
    this.firstPersonRig.visible = true;
    this.menuPreview.visible = false;
    setActive('#visor-vignette', true);
    setActive('#loading-screen', false);
    setActive('#menu-screen', false);
    setActive('#instructions-screen', false);
    setActive('#hud', true);
    this.updateHud(true);
    this.toast('Locate the field kit near the landing beacon.');
  }

  returnToMenu() {
    this.gameRunning = false;
    this.paused = false;
    this.firstPersonRig.visible = false;
    this.menuPreview.visible = true;
    setActive('#visor-vignette', false);
    setActive('#menu-screen', true);
    setActive('#hud', false);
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
      this.toast('You were returned to the Aster-9 landing zone.');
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
    // Keep a deep-space sky while cycling the exoplanet's cold, blue surface light.
    const daylight = clamp(Math.sin(Math.PI * clock), 0, 1);
    const sunrise = clamp(Math.sin(TAU * (clock - 0.25)), -1, 1);
    const hazeNight = new THREE.Color(0x091322);
    const hazeDay = new THREE.Color(0x23425b);
    const haze = hazeNight.clone().lerp(hazeDay, 0.28 + daylight * 0.54);
    this.scene.background.set(0x030713);
    this.scene.fog.color.copy(haze);
    this.hemisphere.intensity = 0.44 + daylight * 1.22;
    this.sun.intensity = 0.28 + daylight * 1.42;
    this.moonLight.intensity = 0.28 + (1 - daylight) * 0.42;
    this.sun.color.setRGB(0.56 + daylight * 0.25, 0.74 + daylight * 0.21, 1);
    this.sun.position.set(Math.cos(TAU * (clock - 0.25)) * 130, Math.max(4, sunrise * 130), Math.sin(TAU * (clock - 0.25)) * 100);
    this.moonLight.position.set(-this.sun.position.x, Math.max(25, -this.sun.position.y), -this.sun.position.z);
    this.sea.material.color.copy(new THREE.Color(0x07152b).lerp(new THREE.Color(0x1b4d70), daylight));
    if (this.starField) this.starField.material.opacity = 0.94 - daylight * 0.18;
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
    setText('#clock-label', `SOL ${this.dayNumber} · ${time}`);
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
    this.updateAstronautMotion(dt);
    this.updateSpaceBackdrop();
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
