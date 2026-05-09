# Echoes of the Void - Moodle'i esitamise dokumentatsioon

## 1. Projekti lühikirjeldus

`Echoes of the Void` on 2D top-down survival horror mäng, mida saab mängida nii üksinda kui ka kahe mängijaga online co-op režiimis. Projekt sisaldab samas repos nii klienti kui ka dedicated serverit.

## 2. Millised põhiloogika osad on paigas

Projekti hetke seisuga on paigas järgmised põhiloogika osad:

- mängija liikumine, jooksmine ja stamina kulumine;
- taskulambi kasutamine, laadimine ja valgustuse süsteem;
- kivide viskamine, heli tekitamine ja kivide mõju vaenlastele;
- vaenlaste AI, sealhulgas patrullimine, heli uurimine ja mängija tagaajamine;
- sanity süsteem ja sanity-ga seotud efektid;
- revive süsteem ehk maha kukkunud kaaslase elustamine;
- eesmärgiobjektid: generaatorid, kangid, sound plate'id, keycard'i loogika, pressure plate'id;
- uste ja väljapääsu avamise loogika;
- mitme leveli tugi ja levelite vahetamine;
- multiplayer lobby süsteem koos rollidega `FLASHLIGHT` ja `STONES`;
- toa salvestamine, taastamine ja kustutamine restore code'i alusel;
- singleplayer, multiplayer ja dedicated serveri toega arhitektuur.

Koodibaasi põhjal on mängus kokku 3 levelit. Kolmandal levelil on lisaks labori mehaanika, slingshot, antidote station'id ja LabEnemy.

## 3. Kuidas projekt käivitada

Allolev juhend on mõeldud lahtikloonitud või GitHubist alla laaditud lähtekoodiga projekti käivitamiseks. Submission zip-i juhendit siin dokumendis ei ole.

### Projekti avamine IDE-s

Kui eesmärk on lihtsalt koodi vaadata, siis võib projekti avada ka ilma käsureata:

- IntelliJ IDEA-s ava kaust, kus asuvad `settings.gradle`, `build.gradle` ja `gradlew.bat`;
- VS Code'is ava seesama projekti juurkaust käsuga `File -> Open Folder`.

Kui projekt avaneb valest kaustast, siis ei pruugi Gradle moodulid õigesti nähtavale tulla. Õige kaust on see, kus asuvad:

- `settings.gradle`
- `build.gradle`
- `gradlew.bat`

IntelliJ IDEA-s võib pärast projekti avamist käivitada ka Gradle aknast:

- klient: `lwjgl3 -> Tasks -> application -> run`
- server: `server -> Tasks -> application -> run`

VS Code'is on kõige kindlam projekt avada IDE-s failide vaatamiseks, aga käivitamine teha eraldi terminalist allpool toodud käskudega.

### Eeldused

- Windows;
- Java 17 või uuem on paigaldatud ja `java` töötab käsurealt;
- projektis on olemas failid `settings.gradle`, `build.gradle` ja `gradlew.bat`.

### Õige kausta kontroll

Kõik käsud tuleb käivitada projekti juurkaustas. See on kaust, kus asuvad:

- `settings.gradle`
- `build.gradle`
- `gradlew.bat`

Kui projekt on kloonitud siia:

```powershell
C:\iti0301-2026_eotv
```

siis mine sellesse kausta nii:

```powershell
cd C:\iti0301-2026_eotv
```

Kui projekt on alla laetud GitHubi zip-ina, siis võib tegelik Gradle projekt olla ühe alamkausta sees. Õige kausta kontrollimiseks töötab see käsk:

```powershell
Get-ChildItem settings.gradle, build.gradle, gradlew.bat
```

Kui kõik kolm faili leitakse, oled õiges kaustas. Kui ei leita, mine järgmisse sisemisse projektikausta ja kontrolli uuesti.

### Kõige kindlam käivitamise viis

Selles projektis on kõige kindlam kasutada Gradle `run` käske, sest need määravad töökausta õigesti ja väldivad `assets` kaustaga seotud vigu.

### Singleplayer

1. Ava PowerShell.
2. Mine projekti juurkausta:

```powershell
cd C:\iti0301-2026_eotv
```

3. Käivita klient:

```powershell
.\gradlew.bat lwjgl3:run
```

4. Kui mäng avaneb, vali peamenüüst `NEW GAME` või `LEVEL SELECT`.

### Kohalik multiplayer

Kohaliku multiplayeri jaoks on vaja kahte PowerShelli akent.

#### Aken 1: server

```powershell
cd C:\iti0301-2026_eotv
.\gradlew.bat server:run
```

Kui server käivitub edukalt, jääb see aken avatuks ja kuulab porte:

- TCP `8081`
- UDP `8089`

#### Aken 2: klient

```powershell
cd C:\iti0301-2026_eotv
.\gradlew.bat lwjgl3:run
```

Mängus:

1. ava `MULTIPLAYER`;
2. sisesta serveri IP-ks `127.0.0.1`;
3. host vajutab `CREATE LOBBY`;
4. teine mängija sisestab sama lobby ID ja vajutab `JOIN LOBBY`.

Kui on vaja kahte klienti samas arvutis testimiseks, tuleb käivitada klient teises aknas veel ühe korra sama käsuga:

```powershell
cd C:\iti0301-2026_eotv
.\gradlew.bat lwjgl3:run
```

### Kui käivitamine ebaõnnestub

- Kui `.\gradlew.bat ...` ei tööta, oled tõenäoliselt vales kaustas.
- Kui server ütleb, et port on kasutusel, on mõni varasem serveriprotsess veel töös.
- Esmakordsel käivitamisel võib Gradle sõltuvuste allalaadimine võtta aega.

## 4. Kuidas klient ühendub kooli serveriga

TalTechi server on meie projekti jaoks juba pidevalt käimas. Seega ei pea hindaja oma masinas serverit eraldi käivitama, kui ta tahab proovida kooli serverit.

Ühendamise juhend:

1. Käivita klient.
2. Ava peamenüüst `MULTIPLAYER`.
3. Sisesta serveri IP-aadress: `193.40.157.63`
4. Host vajutab `CREATE LOBBY`.
5. Teine mängija sisestab sama IP-aadressi ja lobby ID ning vajutab `JOIN LOBBY`.
6. Kui mõlemad mängijad on lobbys, algab mäng automaatselt.

Võrguühenduse andmed:

- serveri IP: `193.40.157.63`
- TCP port: `8081`
- UDP port: `8089`

Lisaks toetab lobby süsteem `restore code` kasutamist. Host saab lobby loomisel taastada varem salvestatud toa ning lobbyga saab liituda ka salakoodi alusel.

## 5. Kuidas kliendi ja serveri loogika on jagatud

### Multiplayeris serveri vastutus

Multiplayeris on server autoritatiivne. Serveris jookseb:

- lobbyde haldus ja mängijate rollide jagamine;
- ruumi ehk `GameRoom` simulatsioon sagedusega 60 uuendust sekundis;
- mängijate sisendi rakendamine serveri maailmale;
- vaenlaste AI ja nende liikumisotsused;
- eesmärgiobjektide kontroll: generaatorid, kangid, sound plate'id, pressure plate'id, antidote station'id;
- revive loogika;
- sanity loogika ja sanity scream event'id;
- leveli lõpp, leveli restart, järgmise leveli laadimine ja victory/game over olek;
- toa salvestamine, laadimine ja taastamine.

### Multiplayeris kliendi vastutus

Klient teeb järgmist:

- kuvab menüüd, HUD-i ja kogu mängu renderduse;
- kogub mängija sisendi ja saadab selle serverile;
- võtab serverilt vastu maailmaseisu ning rakendab selle lokaalsele kuvamisele;
- mängib kohalikke heli- ja visuaalefekte serverilt saadetud event'ide põhjal;
- kuvab serveri vastuseid, nagu lobby loomine, joinimise tulemus ja persistence tulemused.

### Singleplayeri erijuht

Singleplayeris jookseb mänguloogika kliendi sees lokaalselt. Dedicated serverit kasutatakse multiplayeri jaoks.

## 6. Andmevahetuse detailne kirjeldus

Projekt kasutab KryoNetit. Pordid on kirjeldatud klassis `shared/src/main/java/ee/eotv/echoes/net/Network.java`.

- TCP: lobbyde, rollide, salvestamise ja muude usaldusväärsete juhtsündmuste jaoks
- UDP: kiire sisendi ja maailmaseisu vahetamiseks mängu ajal

### Klient -> server

TCP kaudu saadetakse:

- `CreateLobbyRequest`: preferred role, soovitud lobby ID, kas taastada salvestatud tuba, restore code
- `JoinLobbyRequest`: lobby ID või restore code, preferred role
- `LeaveLobbyRequest`
- `SwitchRoleRequest`
- `RestartLevelRequest`
- `ThrowStone`: target X/Y ja viske võimendus
- `DebugCommand`
- `SaveRoomRequest`
- `LoadRoomRequest`
- `DeleteRoomSaveRequest`

UDP kaudu saadetakse:

- `InputState`: liikumissuunad `up/down/left/right`, `run`, `toggleLight`, `crank`, `revive`, `aimAngle`

### Server -> klient

TCP kaudu saadetakse:

- `LobbyJoinedResponse`: kas liitumine/lobby loomine õnnestus, lobby ID, kas mängija on host, staatus, restore code
- `StartGame`: serveri antud player ID ja roll
- `RoomPersistenceResponse`: tegevus `SAVE`, `LOAD` või `DELETE`, kas tegevus õnnestus, sõnaline vastus
- `EchoEvent`
- `SoundEvent`

UDP kaudu saadetakse:

- `WorldState`
- `StoneFlightEvent`

### Mida `WorldState` sisu tasemel kannab

`WorldState` sisaldab detailset seisu, mille põhjal klient renderdab multiplayer maailma:

- `tick` ja `currentLevelIndex`;
- mängijate seis: koordinaadid, kiirus, taskulambi olek, stamina, sanity, ammo, role, flashlight charge, keycard/slingshot/antidote, downed olek;
- vaenlaste seis: asukoht, liikumine, aktiivsus, chasing ning Level 3 puhul stun/lab enemy olek;
- itemid ja `itemDeltas`;
- uste, generaatorite, kangide, sound plate'ide, pressure plate'ide ja antidote station'ite olek;
- `exitUnlocked`, `gameOver` ja `victory`.

### Andmevoo kokkuvõte

1. Klient loob ühenduse serveriga.
2. Klient saadab TCP-ga lobby loomise või liitumise soovi.
3. Server vastab TCP-ga `LobbyJoinedResponse`.
4. Kui tuba on täis, saadab server TCP-ga `StartGame`.
5. Mängimise ajal saadab klient oma `InputState` UDP kaudu serverile.
6. Server uuendab maailma, AI-d ja eesmärgiobjekte.
7. Server saadab igal simulatsioonitsüklil tagasi `WorldState` UDP kaudu.
8. Lisaks saadab server TCP-ga heli- ja echo-event'e ning UDP-ga kivide lennu sündmusi.

## 7. Panuste jaotus

Panuste kordaja on kõigil tiimiliikmetel `1.0`.

| Tiimiliige | Panuse kordaja |
| --- | --- |
| Gregor Aab | `1.0` |
| Alex-Christian Jõgiste | `1.0` |
| Egert Kelder | `1.0` |
