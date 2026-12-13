# 3D-Survival-Game-Unity
Open-world 3D survival game made with Unity. 🎮 

<p align="center">
<img align="center" alt="PNG" src="https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Images/main_menu.jpg?raw=true" />
</p>

<h4 align="center"> 
	3D Survival Game (Geriye Dönüş) - Main Menu 
</h4>
 <br>




<p align="center">
<a href="https://unity3d.com">
<img alt="Made with Unity" src="https://img.shields.io/badge/Made%20with-Unity-57b9d3.svg?logo=unity">
    
<a href="https://github.com/sevketbinali/3D-Survival-Game-Unity/commits">
<img alt="Last commit" src="https://img.shields.io/github/last-commit/sevketbinali/3D-Survival-Game-Unity">
</p>


<p align="center">
<a href="https://github.com/sevketbinali?tab=followers">
<img alt="Last commit" src="https://img.shields.io/github/followers/sevketbinali?style=social">
<a href="https://github.com/sevketbinali/3D-Survival-Game-Unity/stargazers">
<img alt="Last commit" src="https://img.shields.io/github/stars/sevketbinali/3D-Survival-Game-Unity.svg?style=social&label=Star&maxAge=2592000">

</p>
</a>
	
<br>

The project is using the following version of Unity: [Unity 2020.3.35f1](https://unity3d.com/get-unity/download/archive). <br> 
Get the build version for windows_x64 from this [link](https://github.com/sevketbinali/3D-Survival-Game-Unity/releases/tag/alpha-v1.0). <br>
You can find more details [here](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Documentation.pdf). 



### Setup project in Unity :
`git clone https://www.github.com/sevketbinali/3D-Survival-Game-Unity.git` <br>
Open the cloned repository in unity.

### Requirements for Windows :

 Go to [Unity's download page](https://store.unity.com/download) and click “Download Installer for Windows”.<br>
 Install UnityHub.<br>
 With UnityHub opened click **ADD**<br>
 Select the project directory<br>
 Wait unity setup your project <br>
 This project uses URP and the required Unity packages are listed in `Packages/manifest.json`; allow Package Manager to resolve them when opening the project.

### Android phone port :

The Android build runs in landscape and creates touch controls at runtime: a left virtual joystick, right-side drag-to-look area, Jump, Attack/Place, Use, Build/Rotate, Inventory, and Pause buttons. The touch controls respect the device safe area, the existing canvases scale for landscape displays, and the Android quality profile lowers expensive shadows and multisampling.

To export the original Unity scenes, use Unity 2020.3.35f1 with Android Build Support (SDK, NDK, and OpenJDK), let Package Manager resolve `Packages/manifest.json`, then build the enabled Menu and Game scenes for Android. The manually triggered GitHub Actions workflow at `.github/workflows/android-build.yml` does the same and requires `UNITY_EMAIL` and `UNITY_PASSWORD`, plus either `UNITY_LICENSE` containing a Unity `.ulf` Personal license file or `UNITY_SERIAL` for a Professional license. Unity account credentials alone are not sufficient for CI activation.

For a ready-to-build offline Android edition that does not require a Unity license, see [`android-native/`](android-native/README.md). It is a standalone playable mobile adaptation with touch controls, low-poly 3D scenery, gathering, crafting, survival needs, day/night, and local saves; it is **not** an APK export of the original Unity scenes. The workflow `.github/workflows/android-native-build.yml` builds and verifies its APK, uploads a workflow artifact, and publishes a direct GitHub Release download.

### Controls :
 Move  :&nbsp;&nbsp; W, A, S, D or arrow keys. <br>
 Jump :&nbsp;&nbsp; Space button. <br> 
 Open/Close Inventory:&nbsp;&nbsp; "TAB". <br>
 Interact:&nbsp;&nbsp; "E". <br>
 Attack or Gather:&nbsp;&nbsp; Left Mouse Click button.
	
### Gameplays :
	
#### Inventory System :	

![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/inventory-and-pickup.gif)
	
#### Gathering Woods : 
	
![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/gathering-woods.gif)
	
#### Gathering Stones : 
	
![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/gathering-stones.gif)
	
#### Crafting System : 
	
![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/crafting.gif)
	
#### Building System :

![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/building-and-sleep.gif)
	
#### Attacking System : 

![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/attacking.gif)
	
#### Underwater Effect : 

![Gif](https://github.com/sevketbinali/3D-Survival-Game-Unity/blob/master/Screenshots/Gifs/underwater-effect.gif)


### Credits : 

Created by Şevket Binali - sevketbinali@gmail.com

Kenney assets : [Survival Kit](https://www.kenney.nl/assets/survival-kit) &nbsp; [Animated Characters](https://www.kenney.nl/assets/animated-characters)

Lmhpoly assets : [Low Poly Pack](https://www.lmhpoly.com/unity-game-assets)

N-hance assets : [Animals](https://assetstore.unity.com/packages/3d/characters/animals/stylized-wild-animals-pack-159154)

SFX : [Zapsplat](https://www.zapsplat.com/?s=bear+&post_type=music&sound-effect-category-id=) &nbsp; [OpenGameArt](https://opengameart.org)

<a href="https://github.com/sevketbinali/3D-Survival-Game-Unity/stargazers">
     <img alt="Last commit" src="https://img.shields.io/github/stars/sevketbinali/3D-Survival-Game-Unity?style=plastic">
	

