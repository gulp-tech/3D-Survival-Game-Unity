(() => {
  'use strict';

  const $ = (id) => document.getElementById(id);
  const SAVE_KEY = '3d-survival-mobile-save-v1';
  const canvas = $('world');
  const freshState = () => ({ health: 100, hunger: 100, thirst: 100, wood: 0, stone: 0, berries: 3, meat: 0, hasAxe: false });

  let renderer, scene, camera, sun, ambient, player;
  let running = false, paused = false, dead = false;
  let elapsed = 0, previousFrame = 0, uiTimer = 0, saveTimer = 0, toastTimer = 0;
  let cameraYaw = 0, jumpTimer = 0, attackTimer = 0, rngState = 19570417;
  let state = freshState();
  const worldObjects = [];
  const wolves = [];
  const campfires = [];
  const shelters = [];
  const moveInput = { x: 0, y: 0, pointerId: null };
  let lookPointer = null;
  let toastHandle = 0;

  const mat = (color, extra = {}) => new THREE.MeshLambertMaterial({ color, ...extra });
  const shared = {};

  function random() {
    rngState = (rngState * 1664525 + 1013904223) >>> 0;
    return rngState / 4294967296;
  }

  function clamp(value, min, max) { return Math.max(min, Math.min(max, value)); }
  function distanceXZ(a, b) { return Math.hypot(a.x - b.x, a.z - b.z); }

  function init() {
    if (!window.THREE || !window.WebGLRenderingContext) {
      showError('Для запуска игры требуется поддержка WebGL. Обнови Android System WebView и попробуй снова.');
      return;
    }
    try {
      renderer = new THREE.WebGLRenderer({ canvas, antialias: false, powerPreference: 'low-power', alpha: false });
      renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.45));
      renderer.setSize(window.innerWidth, window.innerHeight, false);
      renderer.outputEncoding = THREE.sRGBEncoding;
      renderer.setClearColor(0x748765, 1);

      scene = new THREE.Scene();
      scene.background = new THREE.Color(0x83936f);
      scene.fog = new THREE.Fog(0x83936f, 38, 105);
      camera = new THREE.PerspectiveCamera(47, window.innerWidth / window.innerHeight, 0.1, 150);
      camera.position.set(0, 10, 15);

      ambient = new THREE.HemisphereLight(0xe2eccb, 0x45513a, 0.86);
      scene.add(ambient);
      sun = new THREE.DirectionalLight(0xffe4ad, 0.9);
      sun.position.set(-18, 28, 12);
      scene.add(sun);

      createSharedAssets();
      createGround();
      createPond();
      createPlayer();
      populateWorld();
      bindControls();
      updateMenuContinueState();
      window.addEventListener('resize', onResize, { passive: true });
      window.addEventListener('beforeunload', saveGame);
      document.addEventListener('visibilitychange', onVisibilityChange);
      previousFrame = performance.now();
      requestAnimationFrame(frame);
    } catch (error) {
      console.error(error);
      showError('Не удалось создать 3D-сцену. Перезапусти приложение; если ошибка повторится, обнови Android System WebView.');
    }
  }

  function showError(message) {
    $('error-message').textContent = message;
    $('error-panel').classList.remove('hidden');
  }

  function createSharedAssets() {
    shared.grass = mat(0x586e46);
    shared.dirt = mat(0x8b7954);
    shared.trunk = mat(0x75523b);
    shared.leafA = mat(0x456b43);
    shared.leafB = mat(0x557a4a);
    shared.rock = mat(0x92978a);
    shared.rockDark = mat(0x70796d);
    shared.bush = mat(0x557346);
    shared.berry = mat(0xc76f63);
    shared.player = mat(0xc09a62);
    shared.playerDark = mat(0x344b43);
    shared.skin = mat(0xd4ad7d);
    shared.wolf = mat(0x555a51);
    shared.wolfDark = mat(0x383d38);
    shared.eye = new THREE.MeshBasicMaterial({ color: 0xffd17b });
  }

  function createGround() {
    const ground = new THREE.Mesh(new THREE.PlaneGeometry(190, 190), shared.grass);
    ground.rotation.x = -Math.PI / 2;
    ground.position.y = -0.08;
    scene.add(ground);

    const detailGeometry = new THREE.ConeGeometry(0.065, 0.22, 3);
    const detailMaterial = mat(0x708455);
    const blades = new THREE.InstancedMesh(detailGeometry, detailMaterial, 300);
    const dummy = new THREE.Object3D();
    rngState = 19570417;
    for (let i = 0; i < 300; i++) {
      dummy.position.set((random() - 0.5) * 110, 0.02, (random() - 0.5) * 110);
      dummy.rotation.set(0, random() * Math.PI, (random() - 0.5) * 0.17);
      const scale = 0.5 + random() * 1.3;
      dummy.scale.set(scale, scale, scale);
      dummy.updateMatrix();
      blades.setMatrixAt(i, dummy.matrix);
    }
    blades.instanceMatrix.needsUpdate = true;
    scene.add(blades);

    const path = new THREE.Mesh(new THREE.PlaneGeometry(3.4, 25), shared.dirt);
    path.rotation.x = -Math.PI / 2;
    path.rotation.z = -0.16;
    path.position.set(-11.2, 0.005, 3.5);
    scene.add(path);
  }

  function createPond() {
    const shore = new THREE.Mesh(new THREE.CircleGeometry(6.15, 48), mat(0x9a936c));
    shore.rotation.x = -Math.PI / 2;
    shore.position.set(-21, 0.015, 7);
    scene.add(shore);
    const water = new THREE.Mesh(new THREE.CircleGeometry(5.35, 48), new THREE.MeshLambertMaterial({ color: 0x5a9b9d, emissive: 0x102f31, emissiveIntensity: 0.18 }));
    water.rotation.x = -Math.PI / 2;
    water.position.set(-21, 0.035, 7);
    scene.add(water);
    const glint = new THREE.Mesh(new THREE.CircleGeometry(1.05, 24), new THREE.MeshBasicMaterial({ color: 0x9bd0c5, transparent: true, opacity: 0.27 }));
    glint.rotation.x = -Math.PI / 2;
    glint.scale.set(2.3, 0.8, 1);
    glint.position.set(-20.1, 0.045, 5.6);
    scene.add(glint);
  }

  function createPlayer() {
    const group = new THREE.Group();
    const shadow = new THREE.Mesh(new THREE.CircleGeometry(0.58, 18), new THREE.MeshBasicMaterial({ color: 0x10170f, transparent: true, opacity: 0.22, depthWrite: false }));
    shadow.rotation.x = -Math.PI / 2;
    shadow.position.y = 0.015;
    group.add(shadow);

    const torso = new THREE.Mesh(new THREE.CylinderGeometry(0.28, 0.36, 0.9, 6), shared.player);
    torso.position.y = 1.03;
    group.add(torso);
    const head = new THREE.Mesh(new THREE.SphereGeometry(0.27, 7, 5), shared.skin);
    head.position.y = 1.68;
    group.add(head);
    const cap = new THREE.Mesh(new THREE.SphereGeometry(0.28, 6, 4, 0, Math.PI * 2, 0, Math.PI * 0.48), mat(0x3e5044));
    cap.position.y = 1.76;
    group.add(cap);

    const backpack = new THREE.Mesh(new THREE.BoxGeometry(0.43, 0.55, 0.25), shared.playerDark);
    backpack.position.set(0, 1.02, -0.31);
    group.add(backpack);
    const arms = [];
    for (const side of [-1, 1]) {
      const arm = new THREE.Mesh(new THREE.BoxGeometry(0.16, 0.61, 0.19), shared.player);
      arm.position.set(side * 0.38, 1.03, 0);
      arm.rotation.z = -side * 0.13;
      group.add(arm);
      arms.push(arm);
      const leg = new THREE.Mesh(new THREE.BoxGeometry(0.2, 0.58, 0.22), shared.playerDark);
      leg.position.set(side * 0.15, 0.34, 0.015);
      group.add(leg);
    }

    const axeGroup = new THREE.Group();
    const axeHandle = new THREE.Mesh(new THREE.CylinderGeometry(0.035, 0.045, 0.7, 5), mat(0x745238));
    axeHandle.rotation.z = -0.42;
    axeHandle.position.set(0.49, 1.05, 0.12);
    axeGroup.add(axeHandle);
    const axeHead = new THREE.Mesh(new THREE.BoxGeometry(0.31, 0.21, 0.13), mat(0xb8c1b5));
    axeHead.position.set(0.63, 1.3, 0.12);
    axeGroup.add(axeHead);
    axeGroup.visible = false;
    group.add(axeGroup);

    group.userData.arms = arms;
    group.userData.axe = axeGroup;
    scene.add(group);
    player = group;
  }

  function addResource(id, type, group, hp) {
    group.position.y = 0;
    scene.add(group);
    worldObjects.push({ id, type, mesh: group, hp, maxHp: hp, alive: true });
  }

  function createTree(x, z, index) {
    const group = new THREE.Group();
    const scale = 0.82 + random() * 0.5;
    const trunk = new THREE.Mesh(new THREE.CylinderGeometry(0.18, 0.28, 1.65, 5), shared.trunk);
    trunk.position.y = 0.82;
    group.add(trunk);
    const lower = new THREE.Mesh(new THREE.ConeGeometry(1.0, 1.72, 6), index % 3 === 0 ? shared.leafB : shared.leafA);
    lower.position.y = 1.75;
    group.add(lower);
    const upper = new THREE.Mesh(new THREE.ConeGeometry(0.73, 1.48, 6), index % 2 === 0 ? shared.leafA : shared.leafB);
    upper.position.y = 2.63;
    group.add(upper);
    group.rotation.y = random() * Math.PI * 2;
    group.scale.setScalar(scale);
    group.position.set(x, 0, z);
    group.userData.homeRotation = group.rotation.y;
    addResource('tree-' + index, 'wood', group, 3);
  }

  function createRock(x, z, index) {
    const group = new THREE.Group();
    const size = 0.64 + random() * 0.52;
    const rock = new THREE.Mesh(new THREE.DodecahedronGeometry(0.76, 0), index % 3 === 0 ? shared.rockDark : shared.rock);
    rock.scale.set(1.2 * size, 0.75 * size, 0.93 * size);
    rock.position.y = 0.43 * size;
    rock.rotation.set(random() * 0.5, random() * Math.PI, random() * 0.25);
    group.add(rock);
    group.position.set(x, 0, z);
    addResource('stone-' + index, 'stone', group, 3);
  }

  function createBush(x, z, index) {
    const group = new THREE.Group();
    const size = 0.8 + random() * 0.45;
    for (let i = 0; i < 4; i++) {
      const leaf = new THREE.Mesh(new THREE.IcosahedronGeometry(0.35 + random() * 0.1, 0), shared.bush);
      leaf.position.set((random() - 0.5) * 0.5, 0.32 + random() * 0.18, (random() - 0.5) * 0.5);
      leaf.scale.set(1.2, 0.9, 1.0);
      group.add(leaf);
    }
    for (let i = 0; i < 4; i++) {
      const berry = new THREE.Mesh(new THREE.SphereGeometry(0.075, 6, 4), shared.berry);
      berry.position.set((random() - 0.5) * 0.55, 0.42 + random() * 0.2, (random() - 0.5) * 0.55);
      group.add(berry);
    }
    group.scale.setScalar(size);
    group.position.set(x, 0, z);
    addResource('berry-' + index, 'berry', group, 2);
  }

  function createWolf(id, x, z) {
    const group = new THREE.Group();
    const body = new THREE.Mesh(new THREE.BoxGeometry(0.76, 0.54, 1.18), shared.wolf);
    body.position.set(0, 0.78, -0.02);
    group.add(body);
    const chest = new THREE.Mesh(new THREE.BoxGeometry(0.62, 0.38, 0.3), shared.wolfDark);
    chest.position.set(0, 0.79, 0.42);
    group.add(chest);
    const head = new THREE.Mesh(new THREE.BoxGeometry(0.55, 0.5, 0.52), shared.wolf);
    head.position.set(0, 1.03, 0.67);
    group.add(head);
    const muzzle = new THREE.Mesh(new THREE.BoxGeometry(0.3, 0.18, 0.32), shared.wolfDark);
    muzzle.position.set(0, 0.92, 0.98);
    group.add(muzzle);
    for (const side of [-1, 1]) {
      const ear = new THREE.Mesh(new THREE.ConeGeometry(0.13, 0.32, 4), shared.wolfDark);
      ear.position.set(side * 0.17, 1.38, 0.59);
      group.add(ear);
      const eye = new THREE.Mesh(new THREE.SphereGeometry(0.045, 5, 4), shared.eye);
      eye.position.set(side * 0.2, 1.11, 0.91);
      group.add(eye);
      for (const back of [-1, 1]) {
        const leg = new THREE.Mesh(new THREE.BoxGeometry(0.16, 0.52, 0.18), shared.wolfDark);
        leg.position.set(side * 0.24, 0.32, back * 0.39);
        group.add(leg);
      }
    }
    const tail = new THREE.Mesh(new THREE.CylinderGeometry(0.07, 0.12, 0.62, 5), shared.wolfDark);
    tail.rotation.x = -0.9;
    tail.position.set(0, 0.75, -0.73);
    group.add(tail);
    group.position.set(x, 0, z);
    group.userData.homeX = x;
    group.userData.homeZ = z;
    group.userData.phase = random() * Math.PI * 2;
    scene.add(group);
    wolves.push({ id, mesh: group, hp: 6, alive: true, attackCooldown: 1 + random(), wanderAngle: random() * Math.PI * 2 });
  }

  function populateWorld() {
    rngState = 19570417;
    createTree(5.3, -5.4, 0);
    createRock(-4.2, -5.9, 0);
    createBush(4.2, 4.4, 0);
    createTree(-5.4, 6.2, 1);
    createRock(7.2, 4.5, 1);
    createBush(-2.7, 7.7, 1);

    let treeIndex = 2, rockIndex = 2, bushIndex = 2;
    const clear = (x, z) => Math.hypot(x, z) < 9 || Math.hypot(x + 21, z - 7) < 8;
    for (let i = 0; i < 86; i++) {
      const x = (random() - 0.5) * 88;
      const z = (random() - 0.5) * 88;
      if (!clear(x, z)) createTree(x, z, treeIndex++);
    }
    for (let i = 0; i < 33; i++) {
      const x = (random() - 0.5) * 78;
      const z = (random() - 0.5) * 78;
      if (!clear(x, z)) createRock(x, z, rockIndex++);
    }
    for (let i = 0; i < 34; i++) {
      const x = (random() - 0.5) * 74;
      const z = (random() - 0.5) * 74;
      if (!clear(x, z)) createBush(x, z, bushIndex++);
    }
    createWolf('wolf-1', -16, -13);
    createWolf('wolf-2', 22, -16);
    createWolf('wolf-3', 15, 22);
  }

  function clearWorldEntities() {
    for (const object of worldObjects) scene.remove(object.mesh);
    for (const wolf of wolves) scene.remove(wolf.mesh);
    for (const fire of campfires) scene.remove(fire.mesh);
    for (const shelter of shelters) scene.remove(shelter.mesh);
    worldObjects.length = 0;
    wolves.length = 0;
    campfires.length = 0;
    shelters.length = 0;
  }

  function resetWorld() {
    clearWorldEntities();
    populateWorld();
    player.position.set(0, 0, 0);
    player.rotation.set(0, 0, 0);
    cameraYaw = 0;
    if (player.userData.axe) player.userData.axe.visible = false;
  }

  function bindControls() {
    $('start-button').addEventListener('click', startNewGame);
    $('continue-button').addEventListener('click', continueGame);
    $('inventory-button').addEventListener('click', openInventory);
    $('craft-button').addEventListener('click', openInventory);
    $('pause-button').addEventListener('click', pauseGame);
    $('resume-button').addEventListener('click', resumeGame);
    $('save-menu-button').addEventListener('click', returnToMenu);
    $('new-run-button').addEventListener('click', startNewGame);
    $('retry-button').addEventListener('click', startNewGame);
    $('death-menu-button').addEventListener('click', returnToMenu);
    $('gather-button').addEventListener('click', gatherNearest);
    $('attack-button').addEventListener('click', attackNearest);
    $('jump-button').addEventListener('click', jump);
    $('eat-button').addEventListener('click', eatBerry);
    $('eat-meat-button').addEventListener('click', eatMeat);
    $('axe-recipe').addEventListener('click', craftAxe);
    $('fire-recipe').addEventListener('click', craftCampfire);
    $('shelter-recipe').addEventListener('click', craftShelter);

    document.querySelectorAll('[data-close]').forEach((button) => button.addEventListener('click', () => closeModal(button.dataset.close)));
    $('joystick').addEventListener('pointerdown', onJoyDown);
    $('joystick').addEventListener('pointermove', onJoyMove);
    $('joystick').addEventListener('pointerup', onJoyUp);
    $('joystick').addEventListener('pointercancel', onJoyUp);
    $('joystick').addEventListener('lostpointercapture', onJoyUp);

    canvas.addEventListener('pointerdown', (event) => {
      if (event.clientX < window.innerWidth * 0.32 || !running || paused) return;
      lookPointer = { id: event.pointerId, x: event.clientX, y: event.clientY };
      try { canvas.setPointerCapture(event.pointerId); } catch (_) { /* Older WebView */ }
    });
    canvas.addEventListener('pointermove', (event) => {
      if (!lookPointer || event.pointerId !== lookPointer.id || paused) return;
      const dx = event.clientX - lookPointer.x;
      lookPointer.x = event.clientX;
      lookPointer.y = event.clientY;
      cameraYaw -= dx * 0.008;
    });
    const endLook = (event) => { if (lookPointer && event.pointerId === lookPointer.id) lookPointer = null; };
    canvas.addEventListener('pointerup', endLook);
    canvas.addEventListener('pointercancel', endLook);

    document.addEventListener('contextmenu', (event) => event.preventDefault());
  }

  function onJoyDown(event) {
    if (!running || paused) return;
    event.preventDefault();
    moveInput.pointerId = event.pointerId;
    try { $('joystick').setPointerCapture(event.pointerId); } catch (_) { /* Older WebView */ }
    updateJoystick(event);
  }

  function onJoyMove(event) {
    if (moveInput.pointerId !== event.pointerId) return;
    event.preventDefault();
    updateJoystick(event);
  }

  function onJoyUp(event) {
    if (moveInput.pointerId !== null && event.pointerId !== moveInput.pointerId) return;
    moveInput.pointerId = null;
    moveInput.x = 0;
    moveInput.y = 0;
    $('joy-knob').style.transform = 'translate(0px, 0px)';
  }

  function updateJoystick(event) {
    const rect = $('joystick').getBoundingClientRect();
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + rect.height / 2 - 5;
    const max = Math.min(rect.width, rect.height) * 0.3;
    let dx = event.clientX - cx;
    let dy = event.clientY - cy;
    const length = Math.hypot(dx, dy);
    if (length > max) { dx = dx / length * max; dy = dy / length * max; }
    moveInput.x = clamp(dx / max, -1, 1);
    moveInput.y = clamp(-dy / max, -1, 1);
    $('joy-knob').style.transform = `translate(${dx}px, ${dy}px)`;
  }

  function updateMenuContinueState() {
    let hasSave = false;
    try { hasSave = !!localStorage.getItem(SAVE_KEY); } catch (_) { /* Storage can be disabled */ }
    $('continue-button').classList.toggle('hidden', !hasSave);
  }

  function startNewGame() {
    try { localStorage.removeItem(SAVE_KEY); } catch (_) { /* Storage can be disabled */ }
    resetWorld();
    state = freshState();
    elapsed = 0;
    dead = false;
    beginRun();
    showToast('Собирай ресурсы и подготовься к ночи');
  }

  function continueGame() {
    let saved;
    try { saved = JSON.parse(localStorage.getItem(SAVE_KEY) || 'null'); } catch (_) { saved = null; }
    if (!saved || !saved.state) { startNewGame(); return; }
    resetWorld();
    state = Object.assign(freshState(), saved.state);
    elapsed = Math.max(0, Number(saved.elapsed) || 0);
    player.position.set(Number(saved.x) || 0, 0, Number(saved.z) || 0);
    cameraYaw = Number(saved.cameraYaw) || 0;

    if (Array.isArray(saved.resources)) {
      const byId = new Map(saved.resources.map((item) => [item.id, item]));
      for (const object of worldObjects) {
        const item = byId.get(object.id);
        if (!item) continue;
        object.hp = item.hp;
        if (!item.alive) { object.alive = false; scene.remove(object.mesh); }
      }
    }
    if (Array.isArray(saved.wolves)) {
      for (const data of saved.wolves) {
        const wolf = wolves.find((item) => item.id === data.id);
        if (!wolf) continue;
        wolf.hp = data.hp;
        wolf.alive = data.alive;
        wolf.mesh.position.set(data.x, 0, data.z);
        if (!wolf.alive) scene.remove(wolf.mesh);
      }
    }
    if (Array.isArray(saved.campfires)) saved.campfires.forEach((point) => createCampfire(point.x, point.z));
    if (Array.isArray(saved.shelters)) saved.shelters.forEach((point) => createShelter(point.x, point.z));
    if (player.userData.axe) player.userData.axe.visible = !!state.hasAxe;
    dead = false;
    beginRun();
    showToast('С возвращением. Держись ближе к огню.');
  }

  function beginRun() {
    running = true;
    paused = false;
    dead = false;
    $('menu').classList.add('hidden');
    $('hud').classList.remove('hidden');
    hideAllModals();
    previousFrame = performance.now();
    uiTimer = 0;
    saveTimer = 0;
    updateHud();
    saveGame();
  }

  function pauseGame() {
    if (!running || dead) return;
    paused = true;
    moveInput.x = 0;
    moveInput.y = 0;
    $('joy-knob').style.transform = 'translate(0px, 0px)';
    $('pause-panel').classList.remove('hidden');
    saveGame();
  }

  function resumeGame() {
    $('pause-panel').classList.add('hidden');
    $('inventory-panel').classList.add('hidden');
    paused = false;
    previousFrame = performance.now();
  }

  function returnToMenu() {
    if (!dead) saveGame();
    running = false;
    paused = false;
    moveInput.x = 0;
    moveInput.y = 0;
    hideAllModals();
    $('hud').classList.add('hidden');
    $('menu').classList.remove('hidden');
    updateMenuContinueState();
  }

  function openInventory() {
    if (!running || dead) return;
    paused = true;
    moveInput.x = 0;
    moveInput.y = 0;
    updateInventory();
    $('inventory-panel').classList.remove('hidden');
  }

  function closeModal(id) {
    $(id).classList.add('hidden');
    if (running && !dead) paused = false;
    previousFrame = performance.now();
  }

  function hideAllModals() {
    $('inventory-panel').classList.add('hidden');
    $('pause-panel').classList.add('hidden');
    $('death-panel').classList.add('hidden');
    $('error-panel').classList.add('hidden');
  }

  function onVisibilityChange() {
    if (document.hidden && running && !paused && !dead) pauseGame();
    else if (document.hidden) saveGame();
  }

  function saveGame() {
    if (!running || dead) return;
    const save = {
      state,
      elapsed,
      x: player.position.x,
      z: player.position.z,
      cameraYaw,
      resources: worldObjects.map((object) => ({ id: object.id, hp: object.hp, alive: object.alive })),
      wolves: wolves.map((wolf) => ({ id: wolf.id, hp: wolf.hp, alive: wolf.alive, x: wolf.mesh.position.x, z: wolf.mesh.position.z })),
      campfires: campfires.map((fire) => ({ x: fire.x, z: fire.z })),
      shelters: shelters.map((shelter) => ({ x: shelter.x, z: shelter.z }))
    };
    try { localStorage.setItem(SAVE_KEY, JSON.stringify(save)); } catch (error) { console.warn('Save failed', error); }
  }

  function updateHud() {
    const setMeter = (name, value) => {
      const safe = clamp(value, 0, 100);
      $(name + '-fill').style.width = safe + '%';
      $(name + '-value').textContent = Math.round(safe);
    };
    setMeter('health', state.health);
    setMeter('hunger', state.hunger);
    setMeter('thirst', state.thirst);
    $('wood-count').textContent = state.wood;
    $('stone-count').textContent = state.stone;
    $('berry-count').textContent = state.berries;
    $('meat-count').textContent = state.meat;
    $('day-label').textContent = 'ДЕНЬ ' + String(Math.floor(elapsed / 360) + 1).padStart(2, '0');
    const hour = Math.floor((8 + (elapsed * 24 / 360)) % 24);
    const minute = Math.floor(((8 + (elapsed * 24 / 360)) % 1) * 60);
    $('clock-label').textContent = String(hour).padStart(2, '0') + ':' + String(minute).padStart(2, '0');
    $('hint').textContent = getHint(hour);
    const target = nearestResource(3.7);
    const pondDistance = Math.hypot(player.position.x + 21, player.position.z - 7);
    $('gather-label').textContent = pondDistance < 5.5 && (!target || target.distance > 3.0) ? 'ПИТЬ' : target ? 'ДОБЫТЬ' : 'СОБРАТЬ';
  }

  function getHint(hour) {
    if (hour >= 20 || hour < 6) return 'Ночью хищники ближе — держись у костра';
    if (state.hunger < 30 || state.thirst < 30) return 'Проверь запасы в рюкзаке и не забывай о воде';
    if (!state.hasAxe) return 'Собери дерево и камень — каменный топор ускорит добычу';
    if (!campfires.length) return 'Построй костёр: он согреет и восстановит здоровье';
    return 'Ищи ягоды, строй убежище и следи за сумерками';
  }

  function updateInventory() {
    $('panel-wood').textContent = state.wood;
    $('panel-stone').textContent = state.stone;
    $('panel-berries').textContent = state.berries;
    $('panel-meat').textContent = state.meat;
    $('tool-status').textContent = 'Инструмент: ' + (state.hasAxe ? 'каменный топор' : 'руки');
    $('axe-recipe').classList.toggle('crafted', state.hasAxe);
  }

  function showToast(message) {
    const toast = $('toast');
    toast.textContent = message;
    toast.classList.add('show');
    clearTimeout(toastHandle);
    toastHandle = setTimeout(() => toast.classList.remove('show'), 1900);
  }

  function nearestResource(maxDistance = Infinity) {
    let best = null;
    for (const object of worldObjects) {
      if (!object.alive) continue;
      const distance = distanceXZ(player.position, object.mesh.position);
      if (distance < maxDistance && (!best || distance < best.distance)) best = { object, distance };
    }
    return best;
  }

  function gatherNearest() {
    if (!running || paused || dead) return;
    const target = nearestResource(3.5);
    const pondDistance = Math.hypot(player.position.x + 21, player.position.z - 7);
    if (pondDistance < 5.5 && (!target || target.distance > 2.85)) {
      const gain = Math.min(38, 100 - state.thirst);
      if (gain > 0) { state.thirst += gain; showToast('Ты напился у пруда'); }
      else showToast('Жажда утолена');
      updateHud();
      return;
    }
    if (!target) { showToast('Подойди ближе к дереву, камню или кусту'); return; }
    const object = target.object;
    if (object.type === 'wood') {
      const gain = state.hasAxe ? 3 : 1;
      state.wood += gain;
      object.hp -= state.hasAxe ? 2 : 1;
      showToast(state.hasAxe ? 'Дерево: +' + gain + ' дерева' : 'Дерево: +1 дерево');
    } else if (object.type === 'stone') {
      state.stone += 1;
      object.hp -= 1;
      showToast('Камень: +1 камень');
    } else {
      state.berries += 1;
      object.hp -= 1;
      showToast('Ягоды: +1');
    }
    object.mesh.rotation.z = 0.13;
    setTimeout(() => { if (object.alive) object.mesh.rotation.z = 0; }, 120);
    if (object.hp <= 0) {
      object.alive = false;
      scene.remove(object.mesh);
      if (object.type === 'wood') state.wood += 2;
      if (object.type === 'stone') state.stone += 2;
      if (object.type === 'berry') state.berries += 1;
      showToast(object.type === 'wood' ? 'Дерево повалено · +2 дерева' : object.type === 'stone' ? 'Жила исчерпана · +2 камня' : 'Куст собран');
    }
    updateHud();
    saveGame();
  }

  function attackNearest() {
    if (!running || paused || dead) return;
    let target = null;
    for (const wolf of wolves) {
      if (!wolf.alive) continue;
      const distance = distanceXZ(player.position, wolf.mesh.position);
      if (distance <= 2.9 && (!target || distance < target.distance)) target = { wolf, distance };
    }
    if (!target) { showToast('Хищник слишком далеко'); return; }
    const wolf = target.wolf;
    wolf.hp -= state.hasAxe ? 4 : 2;
    attackTimer = 0.32;
    const dx = wolf.mesh.position.x - player.position.x;
    const dz = wolf.mesh.position.z - player.position.z;
    player.rotation.y = Math.atan2(dx, dz);
    if (wolf.hp <= 0) {
      wolf.alive = false;
      scene.remove(wolf.mesh);
      state.meat += 2;
      showToast('Волк побеждён · +2 мяса');
    } else {
      showToast(state.hasAxe ? 'Топор попал по цели' : 'Удар нанесён · нужен топор');
    }
    updateHud();
    saveGame();
  }

  function jump() {
    if (!running || paused || dead || jumpTimer > 0) return;
    jumpTimer = 0.62;
  }

  function eatBerry() {
    if (state.berries <= 0) { showToast('В рюкзаке нет ягод'); return; }
    if (state.hunger > 92 && state.health > 92) { showToast('Ты пока не голоден'); return; }
    state.berries--;
    state.hunger = clamp(state.hunger + 27, 0, 100);
    state.thirst = clamp(state.thirst + 5, 0, 100);
    updateInventory();
    updateHud();
    showToast('Ягоды восстановили силы');
    saveGame();
  }

  function eatMeat() {
    if (state.meat <= 0) { showToast('В рюкзаке нет мяса'); return; }
    state.meat--;
    state.hunger = clamp(state.hunger + 42, 0, 100);
    state.health = clamp(state.health + 18, 0, 100);
    updateInventory();
    updateHud();
    showToast('Мясо восстановило силы');
    saveGame();
  }

  function canPay(wood, stone) { return state.wood >= wood && state.stone >= stone; }
  function spend(wood, stone) { state.wood -= wood; state.stone -= stone; }

  function craftAxe() {
    if (state.hasAxe) { showToast('Каменный топор уже в рюкзаке'); return; }
    if (!canPay(6, 3)) { showToast('Нужно 6 дерева и 3 камня'); return; }
    spend(6, 3);
    state.hasAxe = true;
    if (player.userData.axe) player.userData.axe.visible = true;
    updateInventory(); updateHud(); saveGame();
    showToast('Каменный топор готов');
  }

  function craftCampfire() {
    if (!canPay(8, 5)) { showToast('Для костра нужно 8 дерева и 5 камня'); return; }
    spend(8, 5);
    const forwardX = -Math.sin(cameraYaw), forwardZ = -Math.cos(cameraYaw);
    createCampfire(player.position.x + forwardX * 2.6, player.position.z + forwardZ * 2.6);
    updateInventory(); updateHud(); saveGame();
    showToast('Костёр поставлен. Подойди к нему погреться.');
  }

  function craftShelter() {
    if (!canPay(18, 8)) { showToast('Для укрытия нужно 18 дерева и 8 камня'); return; }
    spend(18, 8);
    const forwardX = -Math.sin(cameraYaw), forwardZ = -Math.cos(cameraYaw);
    createShelter(player.position.x + forwardX * 3.2, player.position.z + forwardZ * 3.2);
    updateInventory(); updateHud(); saveGame();
    showToast('Укрытие построено');
  }

  function createCampfire(x, z) {
    const group = new THREE.Group();
    const stoneMaterial = mat(0x777d70);
    for (let i = 0; i < 8; i++) {
      const angle = i / 8 * Math.PI * 2;
      const stone = new THREE.Mesh(new THREE.DodecahedronGeometry(0.19, 0), stoneMaterial);
      stone.position.set(Math.cos(angle) * 0.65, 0.11, Math.sin(angle) * 0.65);
      stone.scale.set(1, 0.65, 0.8);
      group.add(stone);
    }
    const logMaterial = mat(0x69452f);
    const logA = new THREE.Mesh(new THREE.CylinderGeometry(0.11, 0.13, 1.1, 5), logMaterial);
    logA.rotation.z = Math.PI / 2;
    logA.position.y = 0.19;
    group.add(logA);
    const logB = logA.clone();
    logB.rotation.set(Math.PI / 2, 0, 0);
    group.add(logB);
    const flame = new THREE.Mesh(new THREE.ConeGeometry(0.34, 0.88, 5), new THREE.MeshBasicMaterial({ color: 0xff9a42 }));
    flame.position.y = 0.62;
    group.add(flame);
    const core = new THREE.Mesh(new THREE.ConeGeometry(0.18, 0.57, 5), new THREE.MeshBasicMaterial({ color: 0xffd685 }));
    core.position.y = 0.54;
    group.add(core);
    group.position.set(x, 0, z);
    scene.add(group);
    campfires.push({ mesh: group, x, z, flame, core });
  }

  function createShelter(x, z) {
    const group = new THREE.Group();
    const wood = mat(0x806044);
    const dark = mat(0x463b2d);
    const back = new THREE.Mesh(new THREE.BoxGeometry(2.3, 1.55, 0.18), wood);
    back.position.set(0, 0.83, -0.78);
    group.add(back);
    for (const side of [-1, 1]) {
      const wall = new THREE.Mesh(new THREE.BoxGeometry(0.18, 1.55, 1.65), wood);
      wall.position.set(side * 1.08, 0.83, 0);
      group.add(wall);
      const post = new THREE.Mesh(new THREE.CylinderGeometry(0.075, 0.09, 2.15, 5), dark);
      post.position.set(side * 1.0, 1.04, 0.72);
      group.add(post);
    }
    const roof = new THREE.Mesh(new THREE.ConeGeometry(1.78, 1.22, 4), mat(0x536247));
    roof.position.y = 1.9;
    roof.rotation.y = Math.PI / 4;
    roof.scale.z = 0.82;
    group.add(roof);
    group.position.set(x, 0, z);
    scene.add(group);
    shelters.push({ mesh: group, x, z });
  }

  function updatePlayer(dt) {
    const length = Math.hypot(moveInput.x, moveInput.y);
    if (length > 0.06) {
      const x = moveInput.x / Math.max(1, length);
      const y = moveInput.y / Math.max(1, length);
      const forwardX = -Math.sin(cameraYaw), forwardZ = -Math.cos(cameraYaw);
      const rightX = Math.cos(cameraYaw), rightZ = -Math.sin(cameraYaw);
      const dx = rightX * x + forwardX * y;
      const dz = rightZ * x + forwardZ * y;
      const speed = state.hunger < 12 || state.thirst < 12 ? 3.1 : 4.6;
      player.position.x = clamp(player.position.x + dx * speed * dt, -54, 54);
      player.position.z = clamp(player.position.z + dz * speed * dt, -54, 54);
      player.rotation.y = Math.atan2(dx, dz);
      const bob = Math.sin(elapsed * 11) * 0.025;
      player.position.y = bob;
      player.userData.arms.forEach((arm, index) => { arm.rotation.x = Math.sin(elapsed * 11 + index * Math.PI) * 0.19; });
    } else {
      player.position.y = jumpTimer > 0 ? Math.sin((0.62 - jumpTimer) / 0.62 * Math.PI) * 0.9 : 0;
      player.userData.arms.forEach((arm) => { arm.rotation.x *= 0.84; });
    }
    if (jumpTimer > 0) {
      jumpTimer = Math.max(0, jumpTimer - dt);
      player.position.y = Math.sin((0.62 - jumpTimer) / 0.62 * Math.PI) * 0.9;
    }
    if (attackTimer > 0) {
      attackTimer = Math.max(0, attackTimer - dt);
      if (player.userData.axe) player.userData.axe.rotation.z = Math.sin((0.32 - attackTimer) / 0.32 * Math.PI) * 0.95;
    } else if (player.userData.axe) player.userData.axe.rotation.z *= 0.72;
  }

  function updateWolves(dt, hour, night) {
    for (const wolf of wolves) {
      if (!wolf.alive) continue;
      const mesh = wolf.mesh;
      const dx = player.position.x - mesh.position.x;
      const dz = player.position.z - mesh.position.z;
      const distance = Math.hypot(dx, dz);
      wolf.attackCooldown -= dt;
      const stalking = night || distance < 9.5;
      if (stalking && distance < 22 && distance > 1.55) {
        const speed = night ? 2.65 : 2.1;
        const nx = dx / Math.max(distance, 0.01), nz = dz / Math.max(distance, 0.01);
        mesh.position.x += nx * speed * dt;
        mesh.position.z += nz * speed * dt;
        mesh.rotation.y = Math.atan2(nx, nz);
      } else if (!night && distance > 13) {
        wolf.wanderAngle += (random() - 0.5) * dt * 0.42;
        mesh.position.x += Math.sin(wolf.wanderAngle) * dt * 0.32;
        mesh.position.z += Math.cos(wolf.wanderAngle) * dt * 0.32;
        mesh.rotation.y = wolf.wanderAngle;
      }
      mesh.position.y = Math.abs(Math.sin(elapsed * 5 + mesh.userData.phase)) * 0.035;
      if (distance < 1.75 && wolf.attackCooldown <= 0) {
        wolf.attackCooldown = 1.65;
        state.health = Math.max(0, state.health - 11);
        showToast('Волк атаковал! Отбеги и нанеси ответный удар.');
        if (state.health <= 0) endGame();
      }
    }
  }

  function updateNeeds(dt) {
    state.hunger = Math.max(0, state.hunger - dt * 0.14);
    state.thirst = Math.max(0, state.thirst - dt * 0.19);
    if (state.hunger <= 0 || state.thirst <= 0) state.health = Math.max(0, state.health - dt * 0.42);
    for (const fire of campfires) {
      if (Math.hypot(player.position.x - fire.x, player.position.z - fire.z) < 5.3) {
        state.health = Math.min(100, state.health + dt * 0.55);
      }
      const pulse = 1 + Math.sin(elapsed * 8 + fire.x) * 0.1;
      fire.flame.scale.set(pulse, pulse, pulse);
      fire.core.scale.y = 0.9 + Math.sin(elapsed * 8 + fire.z) * 0.12;
    }
    if (state.health <= 0) endGame();
  }

  function endGame() {
    if (dead) return;
    dead = true;
    paused = true;
    running = false;
    try { localStorage.removeItem(SAVE_KEY); } catch (_) { /* no-op */ }
    $('death-panel').classList.remove('hidden');
  }

  function updateLighting(hour) {
    const daylight = clamp(Math.sin((hour - 6) / 12 * Math.PI), 0, 1);
    const night = hour >= 20 || hour < 6;
    const skyDay = new THREE.Color(0x899a78);
    const skyNight = new THREE.Color(0x182731);
    const fogDay = new THREE.Color(0x899a78);
    const fogNight = new THREE.Color(0x26313b);
    const blend = 0.16 + daylight * 0.84;
    scene.background.copy(skyNight).lerp(skyDay, blend);
    scene.fog.color.copy(fogNight).lerp(fogDay, blend);
    ambient.intensity = 0.34 + daylight * 0.54;
    sun.intensity = 0.12 + daylight * 0.92;
    sun.position.set(Math.sin(hour / 24 * Math.PI * 2) * 28, 10 + daylight * 22, Math.cos(hour / 24 * Math.PI * 2) * 24);
    return night;
  }

  function updateCamera(dt) {
    const distance = 12.2;
    const desired = new THREE.Vector3(
      player.position.x + Math.sin(cameraYaw) * distance,
      player.position.y + 8.3,
      player.position.z + Math.cos(cameraYaw) * distance
    );
    camera.position.lerp(desired, 1 - Math.exp(-dt * 5.2));
    camera.lookAt(player.position.x, player.position.y + 1.1, player.position.z);
  }

  function frame(now) {
    requestAnimationFrame(frame);
    const dt = Math.min(0.05, Math.max(0, (now - previousFrame) / 1000));
    previousFrame = now;
    if (running && !paused && !dead) {
      elapsed += dt;
      const hour = (8 + (elapsed * 24 / 360)) % 24;
      const night = updateLighting(hour);
      updatePlayer(dt);
      updateWolves(dt, hour, night);
      updateNeeds(dt);
      updateCamera(dt);
      uiTimer += dt;
      saveTimer += dt;
      if (uiTimer > 0.3) { uiTimer = 0; updateHud(); }
      if (saveTimer > 12) { saveTimer = 0; saveGame(); }
    } else if (player) {
      updateCamera(dt || 0.016);
    }
    if (renderer && scene && camera) renderer.render(scene, camera);
  }

  function onResize() {
    if (!renderer || !camera) return;
    const width = Math.max(1, window.innerWidth);
    const height = Math.max(1, window.innerHeight);
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.45));
    renderer.setSize(width, height, false);
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
  }

  window.androidBack = function () {
    if (!$('error-panel').classList.contains('hidden')) return false;
    if (!$('inventory-panel').classList.contains('hidden')) { closeModal('inventory-panel'); return true; }
    if (!$('pause-panel').classList.contains('hidden')) { resumeGame(); return true; }
    if (!$('death-panel').classList.contains('hidden')) { returnToMenu(); return true; }
    if (running && !dead) { pauseGame(); return true; }
    return false;
  };

  init();
})();
