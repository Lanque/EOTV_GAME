# ITI0301-2026

## Echoes of the Void
<img width="2430" height="1348" alt="Gemini_Generated_Image_h21idoh21idoh21i" src="https://github.com/user-attachments/assets/07c6cecc-1fb0-424e-a1f4-d2eb6997697d" />

`Echoes of the Void` is a 2D top-down survival horror game that can be played both solo and as a two-player online co-op experience. Players explore a dark facility, avoid enemies, manage stamina and sanity, and complete level objectives to unlock the exit.

This repository contains both the client and the dedicated server. There is no separate client/server repository for this project.

## Game Description
<img width="632" height="348" alt="image" src="https://github.com/user-attachments/assets/016f7a24-aaca-497b-973c-98e3e4363848" />

The player's goal is to progress through the floors and reach the exit. To do that, the player must find and interact with important level objects:

- generators that must be repaired;
- levers that must be activated by holding interaction;
- sound plates that must be triggered;
- a keycard that opens required doors;
- the exit zone, which only unlocks after the objectives are completed.

The tension comes from limited visibility, enemy pursuit, sound-reactive threats, and the sanity system. In multiplayer, two players must work together: one can use the flashlight and the other can throw stones to distract enemies.

## How to Play
<img width="626" height="349" alt="image" src="https://github.com/user-attachments/assets/67479f14-28be-4332-aaa9-f4e5e32c5581" />

## Ready-to-Run Version

The easiest way to play **Echoes of the Void** is to download the pre-built executable from the Releases page. You do not need to install Java to play this version.

1. Navigate to the **Releases** section on the right side of this GitHub repository.
2. Click on the latest release (e.g., **v1.0 - TalTech Final Submission**).
3. Download the `EchoesOfTheVoid-Windows.zip` file under the **Assets** dropdown.
4. Extract the `.zip` file anywhere on your computer.
5. Open the extracted folder and run `EchoesOfTheVoid.exe`.

### Controls Reminder
* **W, A, S, D** - Move
* **Shift** - Run (consumes stamina)
* **E** - Interact, repair, pull lever, revive
* **F** - Toggle flashlight (Flashlight role only)
* **Left Mouse Button** - Charge and throw a stone (Stones role only)
* **Escape** - Pause menu

---

## Running from Source (For Developers)

If you wish to inspect the code or build the project yourself, ensure you have **Java 17 or newer** installed.

### Singleplayer

1. Launch the client.
2. In the main menu, choose `NEW GAME` or `LEVEL SELECT`.
3. A short mission briefing is shown at the start of the run.
4. Move through the map, avoid enemies, and use light carefully.
5. Find key items and complete the level objectives.
6. Hold `E` to repair generators and activate levers.
7. Once all required objectives are complete, the exit unlocks.
8. Move into the exit zone to finish the floor or win the game.

### Multiplayer

1. Start the dedicated server first.
2. Launch the client for both players.
3. In the main menu, choose `MULTIPLAYER`.
4. Select a role:
   - `FLASHLIGHT` uses the flashlight and improves visibility;
   - `STONES` can throw stones to distract enemies.
5. Enter the server IP address.
6. The host clicks `CREATE LOBBY`.
7. The second player enters the same `Lobby ID` and clicks `JOIN`.
8. When both players are in the lobby, the match starts automatically.
9. In multiplayer, players must cooperate to repair generators, activate required objects, avoid enemies, and revive a downed teammate when needed.
10. To win, both players must reach the unlocked exit zone.

### Controls

If the in-game briefing is skipped or missed, the main controls are:

| Key | Function |
| --- | --- |
| `W A S D` | Move |
| `Shift` | Run, consumes stamina |
| Mouse | Aim / look direction |
| `F` | Toggle flashlight |
| `R` | Recharge / crank flashlight |
| `E` | Interact, repair, pull lever, revive |
| Left Mouse Button | Charge and throw a stone |
| `Esc` | Pause menu |
| `F10` | Developer menu |
| `L` | Lighting debug toggle |

Notes:

- only the appropriate role can use the flashlight;
- only the appropriate role can throw stones;
- keybinds can be changed in `SETTINGS -> KEYBINDS`.

## Running the Game Locally

## Using the Submission Zip

If you received this project as `EchoesOfTheVoid_submission.zip`:

1. Extract `EchoesOfTheVoid_submission.zip`.
2. To inspect the code, open the extracted project folder in IntelliJ IDEA or another Java IDE.
3. To run the client, extract `lwjgl3/build/distributions/lwjgl3-1.0.0.zip`.
4. Start the client on Windows with:

```powershell
lwjgl3-1.0.0\bin\lwjgl3.bat
```

5. To run the dedicated server, extract `server/build/distributions/server-1.0.0.zip`.
6. Start the server on Windows with:

```powershell
server-1.0.0\bin\server.bat
```

7. If needed, ensure Java 17 or newer is installed.

The submission zip contains both the full source code and prebuilt runnable distributions.

### Prerequisites

- Git
- Java 17 or newer
- Gradle Wrapper is included in the repository (`gradlew` / `gradlew.bat`)

Important:

- if you downloaded the project as a zip from GitHub, the actual Gradle project may be inside a nested folder such as `iti0301-2026_eotv-main\iti0301-2026_eotv-main`;
- always run `gradlew` commands from the folder that contains `settings.gradle`, `build.gradle`, and `gradlew.bat`.

### 1. Clone the Project

```bash
git clone <repo-url>
cd iti0301-2026_eotv
```

If you downloaded the repository as a zip instead of cloning it, first move into the inner project directory if needed:

```powershell
cd .\iti0301-2026_eotv-main
```

### 2. Build and Run the Server

Windows:

```powershell
cd C:\path\to\project
.\gradlew.bat server:jar
java -jar server\build\libs\EchoesOfTheVoid-server.jar
```

macOS / Linux:

```bash
cd /path/to/project
./gradlew server:jar
java -jar server/build/libs/EchoesOfTheVoid-server.jar
```

The server uses these default ports:

- TCP `8081`
- UDP `8089`

If the server fails to start because the port is already in use, another server process is probably still running on the machine.

### 3. Build and Run the Client

Windows:

```powershell
cd C:\path\to\project
.\gradlew.bat lwjgl3:jar
java -jar lwjgl3\build\libs\EchoesOfTheVoid-1.0.0.jar
```

macOS / Linux:

```bash
cd /path/to/project
./gradlew lwjgl3:jar
java -jar lwjgl3/build/libs/EchoesOfTheVoid-1.0.0.jar
```

For development, you can also launch the client directly with Gradle:

Windows:

```powershell
cd C:\path\to\project
.\gradlew.bat lwjgl3:run
```

macOS / Linux:

```bash
cd /path/to/project
./gradlew lwjgl3:run
```

### 4. Local Multiplayer Test

1. Start the server.
2. Launch two client instances.
3. Connect both clients to `127.0.0.1`.
4. The first player creates a lobby.
5. The second player joins using the same `Lobby ID`.

### 5. Local Singleplayer Test

1. Launch only the client.
2. Choose `NEW GAME` or `LEVEL SELECT`.
3. Optionally use `SAVE GAME` and `LOAD GAME` from the pause menu.

## Technologies Used

- Java 17+ runtime, with the project compiled to Java 8 target compatibility
- LibGDX `1.14.0`
- LWJGL3 backend for desktop
- KryoNet `2.22.0-RC1`
- Box2D through LibGDX `1.14.0`
- box2dlights `1.5`
- Gradle Wrapper

## Game Features

| Feature | Description |
| --- | --- |
| Singleplayer | Solo gameplay across multiple floors, with progress carried into the next floor |
| 2-player multiplayer | Two players can join the same lobby through the dedicated server |
| Role-based co-op | Multiplayer roles are `Flashlight` and `Stones`, each with different abilities |
| Dedicated server | The server runs as a separate process and manages lobbies and world state |
| Generator / lever / sound plate objective system | The exit only opens after all required map objectives are completed |
| Dynamic lighting | Darkness and light directly affect visibility and atmosphere |
| Enemy AI | Enemies patrol, investigate sounds, and chase players |
| Stone throwing | Stone throws create sound and can be used to mislead enemies |
| Sanity system | Darkness and isolation affect sanity and can trigger hallucinations |
| Save / load | Singleplayer progress can be saved and loaded from the pause menu |
| Settings and key rebinding | Volume, fullscreen, and keybinds can be changed in-game |

## Authors

- Gregor Aab
- Alex-Christian Jogiste
- Egert Kelder

## Connecting the Client to the TalTech Server

The TalTech dedicated server is already running continuously, so players do not need to start the server manually.

1. Launch the client.
2. Open `MULTIPLAYER`.
3. Enter the server IP address: `193.40.157.63`
4. The host creates a lobby and shares the `Lobby ID` with the second player.
5. The second player enters the same IP address and `Lobby ID` to join.

Connection summary:

- Server IP: `193.40.157.63`
- TCP port: `8081`
- UDP port: `8089`
- The dedicated server is already running continuously on the TalTech machine
- This project contains both the client and the server in the same repository, so there is no separate repository link to add

