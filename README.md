# Verkehrsinfarkt

This README is available in English below.

---

## Anwendung starten

### Start über IntelliJ IDEA

1. Das Projekt in IntelliJ IDEA öffnen.
2. Warten, bis Gradle alle Abhängigkeiten geladen hat.
3. Die Datei `src/main.kt` öffnen.
4. Die Anwendung über den grünen Startpfeil neben der `main`-Funktion starten.

Nach dem Start öffnet sich zuerst die Kalibrierungsansicht. Anschließend kann zwischen dem Offline- und Online-Modus gewählt werden.

## Beamer einrichten

1. Den Beamer leicht wackeln, sodass sich die Projektionseinstellungen öffnen.
2. Sobald der Beamer den Fokus eingestellt hat, die mittlere Taste der Fernbedienung drücken.
3. Das Projektionsfenster so ausrichten, dass die schwarze Fläche nicht angestrahlt wird.
4. Falls der Fokus nicht scharf genug ist, einmal mit moderater Stärke auf den Tisch schlagen, damit sich der Fokus neu einstellt.

## Kamera einrichten

Die Kamera muss so über der Spielfläche angebracht sein, dass die gesamte projizierte Tischfläche sichtbar ist.

Vor dem Start sollte geprüft werden:

- Die Kamera ist angeschlossen.
- Keine andere Anwendung verwendet die Kamera.
- Die gesamte Tischfläche ist im Kamerabild sichtbar.
- Kamera und Projektor werden nach der Kalibrierung nicht mehr bewegt.
- Auf der Tischfläche befinden sich während der Kalibrierung keine Straßen oder anderen Objekte.

## Kamera kalibrieren

Beim Start der Anwendung wird automatisch ein ChArUco-Muster auf die Spielfläche projiziert. Dieses Muster wird verwendet, um das Kamerabild korrekt auf die Tischfläche auszurichten.

1. Sicherstellen, dass das vollständige ChArUco-Muster von der Kamera gesehen wird.
2. Darauf achten, dass keine Ecke des Musters verdeckt ist.
3. Auf **„Rahmen erfassen“** klicken.
4. Kurz warten, während die Kamera das Muster erkennt.
5. Bei erfolgreicher Kalibrierung erscheint die Meldung **„Kalibrierung gespeichert“**.
6. Anschließend mit **„Weiter“** zur Verbindungsansicht wechseln.

Falls die Kalibrierung fehlschlägt, werden die nicht erkannten Eckpunkte angezeigt. In diesem Fall sollte geprüft werden:

- Ist das vollständige Muster im Kamerabild sichtbar?
- Ist das Bild ausreichend hell und scharf?
- Wird ein Teil des Musters verdeckt?
- Sind Kamera oder Projektor während der Aufnahme bewegt worden?

Die Kalibrierung wird gespeichert und bei späteren Kameraaufnahmen erneut verwendet. Sie kann in den Einstellungen über **„Kalibrieren“** wiederholt werden.

## Offline-Modus
Im Offline-Modus ist keine Verbindung zum Simulationsserver erforderlich.

1. Auf der Verbindungsseite **„Offline spielen“** auswählen.
2. Ein Level auswählen.
    - Mit **„Vorherige Seite“** und **„Nächste Seite“** kann zwischen den Level-Seiten navigiert werden.
    - Über den Button **„Gespeicherte Level“** können zuvor gespeicherte Spielstände geladen werden.
3. Das Straßennetz erkennen lassen.
4. Die Simulation starten.

## Online- / Multi-Tisch-Modus
Im Online-Modus können mehrere Spielfelder innerhalb einer gemeinsamen Welt verbunden werden.

1. Auf der Verbindungsseite **„Verbinden“** auswählen.
2. Eine vorhandene Welt auswählen oder eine neue Welt erstellen.
3. Ein freies Spielfeld auswählen.
4. Das Straßennetz erkennen lassen.
5. Übergänge zu benachbarten Spielfeldern verwenden.
6. Die Simulation starten.

Im Einstellungsfenster können das Spielfeld der aktuellen Welt sowie die Welt selbst geändert werden.
## Das Spielprinzip

Bei "Verkehrsinfarkt" geht es darum, ein funktionierendes und effizientes Straßennetz aufzubauen, um den Verkehr in vorgegebenen Szenarien zu bewältigen. Das Spiel ist in zwei Hauptphasen unterteilt:

### 1. Konstruktionsphase
In dieser Phase baust du das Straßennetz auf.

*   **Ziel:** Verbinde die auf dem Tisch vorgegebenen **Quellen** (wo Fahrzeuge starten) mit den passenden **Senken** (wo Fahrzeuge ankommen müssen).
*   **Farb-Zuordnung:** Jede Quelle erzeugt Fahrzeuge mit einer bestimmten Farbe. Diese Fahrzeuge müssen zu der Senke mit der entsprechenden Farbe geleitet werden. Ein Netz ist erst dann vollständig, wenn für jede Farbe ein durchgehender Weg von der Quelle zur richtigen Senke existiert.
*   **Straßenelemente:** Du baust das Netz mit physischen Straßenelementen, die du auf den Tisch legst. Das System erkennt diese und projiziert das digitale Netz zurück auf die Oberfläche. Es gibt auch Brücken und Rampen, um Straßen auf verschiedenen Ebenen (0, 1, 2) zu bauen.

### 2. Simulationsphase
Sobald dein Netz vollständig ist, kannst du die Simulation starten.

*   **Fahrzeug-Generation:** Die Quellen beginnen, Fahrzeuge zu erzeugen. Du kannst für jede Quelle konfigurieren:
    *   **Fahrzeugtypen:** Wähle zwischen **Auto, Lastwagen und Motorrad**. Jeder Typ hat eigene Eigenschaften wie Länge, Höchstgeschwindigkeit und Beschleunigung.
    *   **Spawn-Intervall:** Lege fest, in welchem zeitlichen Abstand Fahrzeuge erscheinen.
    *   **Startgeschwindigkeit:** Definiere die Anfangsgeschwindigkeit der Fahrzeuge.
*   **Verkehrslogik:** Die Fahrzeuge suchen sich den kürzesten Weg zu ihrer Ziel-Senke. Sie halten Abstand zueinander, passen ihre Geschwindigkeit in Kurven an und versuchen, Kollisionen zu vermeiden. An Kreuzungen gilt das Reißverschlussprinzip.
*   **Ziel der Simulation:** Das Ziel ist, einen effizienten Verkehrsfluss ohne Staus ("Verstopfung") oder komplette Stillstände ("Verklemmung") zu erreichen. Nach Ablauf der Simulation erhältst du eine statistische Auswertung (z.B. Anzahl angekommener Fahrzeuge, Durchschnittsgeschwindigkeit), um zu bewerten, wie gut dein Straßennetz funktioniert hat.

## Steuerung der Simulation

Nachdem ein Level oder eine Welt ausgewählt wurde, gelangt man in die Spielansicht. Hier können das Straßennetz aufgebaut und die Simulation gesteuert werden.

### Hauptbildschirm-Buttons
- **Einstellungen** (Zahnrad-Symbol): Öffnet das Einstellungsmenü.
- **Kamera Erfassung**: Startet die Kameraerkennung des Straßennetzes.
- **Starte Simulation**: Startet oder pausiert die Verkehrssimulation.
- **Zur Übersicht**: Kehrt zur Level- bzw. Weltauswahl zurück.
- **Speichern**: Speichert den aktuellen Zustand.

### Einstellungsmenü
- **Simulationsgeschwindigkeit**: Passt die Geschwindigkeit der Simulation an.
- **Wetterlage**: Ändert die Wetterbedingungen.
- **Farbenblind Modus**: Aktiviert einen Modus mit angepassten Farben.
- **Dunkler Modus**: Wechselt zwischen hellem und dunklem Design.
- **Sprache**: Ändert die Anzeigesprache.
- **Kalibrieren**: Startet die Kamera-Kalibrierung erneut.
- **Aktuelle Welt**: Zeigt Informationen zur aktuellen Welt im Online-Modus an.

## Projektstruktur

Das Projekt ist in mehrere logische Pakete unter `STP_Team_F/src` unterteilt:

*   `main.kt`: Der Haupteinstiegspunkt der Anwendung.
*   `scenes`: Enthält die verschiedenen Ansichten (Szenen) der Anwendung.
*   `model`: Beinhaltet die zentralen Datenmodelle der Simulation.
*   `service`: Enthält die Logik zur Steuerung der Simulation, Server-Kommunikation und Bilderkennung.
*   `dto`: Definiert Datenstrukturen für die Server-Kommunikation.
*   `utils`: Beinhaltet Hilfsklassen und Erweiterungsfunktionen wie `Localization.kt`.

---

# Verkehrsinfarkt (English)

## Starting the Application

### Start via IntelliJ IDEA

1. Open the project in IntelliJ IDEA.
2. Wait for Gradle to load all dependencies.
3. Open the file `src/main.kt`.
4. Start the application using the green play button next to the `main` function.

After starting, the calibration view will open first. You can then choose between offline and online mode.

## Beamer Setup

1. Gently shake the projector until the projection settings appear.
2. Once the projector has finished adjusting the focus, press the center button on the remote control.
3. Adjust the projected image so that the black area is not illuminated.
4. If the focus is still not sharp enough, tap the table with moderate force once to trigger the projector to readjust its focus.

## Camera Setup

The camera must be positioned above the playing surface so that the entire projected table area is visible.

Before starting, you should check:

- The camera is connected.
- No other application is using the camera.
- The entire table surface is visible in the camera image.
- The camera and projector are not moved after calibration.
- There are no roads or other objects on the table surface during calibration.

## Camera Calibration

When the application starts, a ChArUco pattern is automatically projected onto the playing surface. This pattern is used to correctly align the camera image with the table surface.

1. Ensure that the complete ChArUco pattern is visible to the camera.
2. Make sure that no corner of the pattern is obscured.
3. Click on **“Capture frame”**.
4. Wait briefly while the camera detects the pattern.
5. On successful calibration, the message **“Calibration saved”** will appear.
6. Then, switch to the connection view by clicking **“Continue”**.

If calibration fails, the unrecognized corner points will be displayed. In this case, you should check:

- Is the complete pattern visible in the camera image?
- Is the image sufficiently bright and sharp?
- Is any part of the pattern obscured?
- Were the camera or projector moved during the capture?

The calibration is saved and reused for subsequent camera captures. It can be repeated in the settings via **“Calibrate”**.

## Offline Mode
In offline mode, no connection to the simulation server is required.

1. On the connection page, select **“Play offline”**.
2. Select a level.
    - You can navigate between level pages using **“Previous Page”** and **“Next Page”**.
    - Previously saved game states can be loaded via the **“Saved Levels”** button.
3. Let the road network be detected.
4. Start the simulation.

## Online / Multi-Table Mode
In online mode, multiple game boards can be connected within a shared world.

1. On the connection page, select **“Connect”**.
2. Select an existing world or create a new one.
3. Select a free game board.
4. Let the road network be detected.
5. Use transitions to adjacent game boards.
6. Start the simulation.

In the settings window, the game field of the current world as well as the world itself can be changed.
## The Game Principle

"Verkehrsinfarkt" is about building a functional and efficient road network to manage traffic in predefined scenarios. The game is divided into two main phases:

### 1. Construction Phase
In this phase, you build the road network.

*   **Goal:** Connect the predefined **Sources** (where vehicles start) on the table to the matching **Sinks** (where vehicles must arrive).
*   **Color-Matching:** Each source generates vehicles of a specific color. These vehicles must be routed to the sink of the corresponding color. A network is only complete when there is a continuous path from the source to the correct sink for each color.
*   **Road Elements:** You build the network using physical road elements that you place on the table. The system detects them and projects the digital network back onto the surface. There are also bridges and ramps to build roads on different levels (0, 1, 2).

### 2. Simulation Phase
Once your network is complete, you can start the simulation.

*   **Vehicle Generation:** The sources begin to generate vehicles. You can configure each source:
    *   **Vehicle Types:** Choose between **Car, Truck, and Motorcycle**. Each type has its own properties like length, max speed, and acceleration.
    *   **Spawn Interval:** Define the time interval at which vehicles appear.
    *   **Start Speed:** Define the initial speed of the vehicles.
*   **Traffic Logic:** Vehicles find the shortest path to their target sink. They maintain a safe distance from each other, adjust their speed in curves, and try to avoid collisions. At intersections, a zipper merge principle is applied.
*   **Goal of the Simulation:** The goal is to achieve an efficient traffic flow without traffic jams ("Congestion") or complete standstills ("Deadlock"). After the simulation, you receive a statistical evaluation (e.g., number of arrived vehicles, average speed) to assess how well your road network performed.

## Simulation Control

After selecting a level or world, you enter the game view. Here, you can build the road network and control the simulation.

### Main Screen Buttons
- **Settings** (Gear icon): Opens the settings menu.
- **Camera Detection**: Starts the camera detection of the road network.
- **Start Simulation**: Starts or pauses the traffic simulation.
- **Back to Overview**: Returns to the level or world selection.
- **Save**: Saves the current state.

### Settings Menu
- **Simulation speed**: Adjusts the speed of the simulation.
- **Weather**: Changes the weather conditions.
- **Colorblind mode**: Activates a mode with adjusted colors.
- **Dark Mode**: Switches between light and dark themes.
- **Language**: Changes the display language.
- **Calibrate**: Restarts the camera calibration.
- **Current world**: Displays information about the current world in online mode.

## Project Structure

The project is divided into several logical packages under `STP_Team_F/src`:

*   `main.kt`: The main entry point of the application.
*   `scenes`: Contains the different views (scenes) of the application.
*   `model`: Contains the core data models of the simulation.
*   `service`: Contains the logic for controlling the simulation, server communication, and image recognition.
*   `dto`: Defines data structures for server communication.
*   `utils`: Contains helper classes and extension functions like `Localization.kt`.