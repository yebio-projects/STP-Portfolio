# Aufgabe: Road Detection am Tabellenrand stabilisieren

## Ausgangslage

Wenn eine rote Level-0-Strasse bis an den Rand des Erkennungsbereichs oder leicht darueber hinaus gelegt wird, kann die HSV-Maskierung am Rand einen grossen roten Bereich erkennen. Dieser rote Randbereich landet aktuell in der Segment-/Graph-Erkennung und erzeugt am Tabellenrand sichtbare und logische Knicke.

Das Problem soll nicht nur im Rendering kaschiert werden. Der fehlerhafte Randbereich soll nicht als Knick in den Graphen kommen.

Betroffene Pipeline:

- `src/service/camera/RoadDetection.kt`
- `detectRoadSegments`
- `detectRoadSegmentsForElevation`
- `simplifyRoadSegment`
- `connectElevationTransitions`
- `bridgeSegmentGaps`
- `addRoadSegmentsToGraph`

## Ziel

Nur rote Level-0-Strassenenden in einem kleinen Randbereich des Spielfelds sollen stabilisiert werden.

Wenn ein Level-0-Strassenende innerhalb des Randbereichs liegt und die lokale Strassenrichtung orthogonal genug zum naechsten Rand verlaeuft, dann wird der Strassenverlauf innerhalb dieses Randbereichs gerade und orthogonal zum Rand korrigiert.

Das Ziel ist:

- kein falscher Knick am Bildschirmrand,
- kein grosser roter Randartefakt im Graph,
- ein Road-Endpunkt, der sauber am Spielfeldrand endet,
- gutes Zusammenspiel mit der bestehenden Transitionlogik.

## Nicht-Ziele

- Keine Korrektur fuer Level 1 oder Level 2.
- Keine Korrektur fuer Strassen, die parallel am Rand entlanglaufen.
- Keine Aenderung der HSV-Farbwerte als primaere Loesung.
- Keine Aenderung an Kameraaufnahme oder ChArUco-Kalibrierung.
- Keine extra Behandlung von Sources oder Sinks.
- Keine Tests in der ersten Implementierungsstufe.
- Keine Debug-Visualisierung mit extra Markierung.

## Entwickler-Konstanten

Neue Konstanten in `Constants.kt`:

```kotlin
const val ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM = 3.0
const val ROAD_DETECTION_EDGE_ORTHOGONAL_CONE_DEGREES = 50.0
```

Bedeutung:

- `ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM`: Breite des Randbereichs innerhalb des Spielfelds. Initial `3.0 cm`.
- `ROAD_DETECTION_EDGE_ORTHOGONAL_CONE_DEGREES`: Innenwinkel des erlaubten Richtungskegels. Initial `50.0 Grad`, also `25.0 Grad` Abweichung je Seite von der Orthogonalen.

Die Werte sollen von Entwicklern vor Programmstart leicht anpassbar sein. Eine Laufzeit-Konfiguration in der UI ist nicht erforderlich.

Die Tabellenmasse kommen weiterhin aus:

- `Constants.ROAD_DETECTION_TABLE_WIDTH_CM`
- `Constants.ROAD_DETECTION_TABLE_HEIGHT_CM`

## Regeln

### Geltungsbereich

Die Korrektur gilt nur fuer:

- Segment-Endpunkte,
- Level 0,
- rote Strassen,
- Punkte innerhalb des Rand-Paddings.

Innenbereiche des Graphen bleiben unveraendert.

### Randzuordnung

Ein Endpunkt wird dem naechsten Spielfeldrand zugeordnet:

- `x = 0.0`: linker Rand
- `x = tableWidthCm`: rechter Rand
- `y = 0.0`: oberer Rand
- `y = tableHeightCm`: unterer Rand

Wenn ein Punkt nahe an zwei Raendern liegt, z. B. in einer Ecke, wird trotzdem der naechste Rand verwendet. Bei exakt gleichem Abstand kann eine deterministische Reihenfolge verwendet werden, z. B. links, rechts, oben, unten.

### Orthogonalitaet

Die lokale Strassenrichtung am Rand muss innerhalb des Kegels liegen.

Erwartete Richtungen:

- linker/rechter Rand: horizontal, also entlang der x-Achse
- oberer/unterer Rand: vertikal, also entlang der y-Achse

Die Richtung darf in beide Vorzeichenrichtungen zeigen. Entscheidend ist nur die Achse, nicht ob der Vektor nach innen oder nach aussen zeigt.

Mit `ROAD_DETECTION_EDGE_ORTHOGONAL_CONE_DEGREES = 50.0` sind also `25.0 Grad` Abweichung von der Rand-Orthogonalen erlaubt.

Wenn die Richtung ausserhalb dieses Kegels liegt, wird das Segment nicht korrigiert. Parallele Randstrassen werden dadurch ausgeschlossen.

## Vorgeschlagener Algorithmus

### 1. Funktion ergaenzen

In `RoadDetection.kt`:

```kotlin
private fun stabilizeLevelZeroSegmentsAtTableEdges(
    segments: List<List<RoadPoint>>
): List<List<RoadPoint>>
```

Die Funktion verarbeitet nur Segmente, deren Punkte `elevation == 0` haben. Andere Segmente werden unveraendert zurueckgegeben.

### 2. Endpunktseite bestimmen

Pro Segment werden nur `first()` und `last()` betrachtet.

Fuer jede Endpunktseite:

1. Bestimme den naechsten Spielfeldrand.
2. Pruefe, ob der Endpunkt innerhalb `ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM` zu diesem Rand liegt.
3. Wenn nicht, keine Korrektur.

### 3. Lokale Richtung pruefen

Die lokale Richtung soll aus dem Strassenverlauf kurz vor dem Rand abgeleitet werden.

Vorschlag fuer eine einfache robuste erste Version:

- Suche vom Endpunkt aus in Richtung Segmentinneres den ersten Punkt ausserhalb des Rand-Paddings.
- Falls kein Punkt ausserhalb existiert, nimm den am weitesten innen liegenden verfuegbaren Segmentpunkt.
- Berechne die Richtung zwischen diesem Innenpunkt und dem Endpunkt.
- Pruefe diese Richtung gegen den Orthogonalitaets-Kegel.

Keine separate `8cm`-Sample-Konstante verwenden. Die Pufferbreite selbst definiert den relevanten Korrekturbereich.

### 4. Punkte im Randbereich korrigieren

Wenn die Richtung gueltig ist:

1. Bestimme alle Punkte auf dieser Segmentseite, die innerhalb des Rand-Paddings liegen.
2. Lasse alle Punkte ausserhalb des Rand-Paddings unveraendert.
3. Korrigiere die Punkte innerhalb des Randbereichs so, dass sie orthogonal zum zugeordneten Rand verlaufen.
4. Setze den Endpunkt auf den Spielfeldrand:
   - linker Rand: `x = 0.0`
   - rechter Rand: `x = tableWidthCm`
   - oberer Rand: `y = 0.0`
   - unterer Rand: `y = tableHeightCm`

Konkrete Korrektur:

- Linker/rechter Rand:
  - `x` bleibt bzw. wird in Richtung Rand auf den gueltigen Bereich geklemmt.
  - `y` wird fuer alle korrigierten Randpunkte auf einen stabilen Wert gesetzt, z. B. den `y`-Wert des ersten Punktes direkt ausserhalb des Rand-Paddings.
- Oberer/unterer Rand:
  - `y` bleibt bzw. wird in Richtung Rand auf den gueltigen Bereich geklemmt.
  - `x` wird fuer alle korrigierten Randpunkte auf einen stabilen Wert gesetzt, z. B. den `x`-Wert des ersten Punktes direkt ausserhalb des Rand-Paddings.

Damit wird nicht extrapoliert. Der Verlauf ausserhalb des Randbereichs bleibt erhalten, und nur der problematische Randbereich wird geradegezogen.

### 5. Ueberstand behandeln

Wenn Punkte ausserhalb des Spielfelds erkannt werden, sollen sie nicht als ausserhalb liegender Graphteil erhalten bleiben.

Fuer korrigierte Rand-Endpunkte gilt:

- Koordinaten werden auf den Spielfeldbereich begrenzt.
- Der Endpunkt wird auf den Rand geholt.
- Nur der Teil der Strasse, der im Spielfeld liegt, bleibt relevant.

## Einbaupunkt

Die Randkorrektur soll vor `connectElevationTransitions` und vor `bridgeSegmentGaps` laufen.

Empfohlener Einbaupunkt in `detectRoadSegments`:

```kotlin
val segments = (0..2).flatMap { elevation ->
    detectRoadSegmentsForElevation(...)
}

val edgeStableSegments = stabilizeLevelZeroSegmentsAtTableEdges(segments)
val segmentsWithOcclusionBridges = connectSameElevationGapsAcrossOccluders(edgeStableSegments)
val segmentsWithTransitions = connectElevationTransitions(segmentsWithOcclusionBridges)
val patchedSegments = bridgeSegmentGaps(segmentsWithTransitions)
```

Die Stabilisierung muss vor `connectSameElevationGapsAcrossOccluders` passieren, damit Randartefakte nicht erst durch Occlusion-, Transition- oder Gap-Bridging weiterverarbeitet werden.

## Debug-Logging

Wenn es wenig Aufwand ist, Debug-Logs nur bei aktivem `Constants.DEBUG_SIMULATION` ergaenzen:

- Segment-Endpunkt wurde am Rand korrigiert.
- Segment-Endpunkt war im Randbereich, wurde aber wegen Winkel ausserhalb des Kegels nicht korrigiert.

Keine extra Debug-Bild-Markierung erforderlich.

## Akzeptanzkriterien

1. Nur Level-0-Strassen werden durch die neue Randkorrektur veraendert.
2. Eine rote Strasse, die orthogonal auf den linken oder rechten Rand zulauft, endet sauber bei `x = 0.0` oder `x = ROAD_DETECTION_TABLE_WIDTH_CM`.
3. Eine rote Strasse, die orthogonal auf den oberen oder unteren Rand zulauft, endet sauber bei `y = 0.0` oder `y = ROAD_DETECTION_TABLE_HEIGHT_CM`.
4. Punkte im Rand-Padding werden geradegezogen, solange die lokale Richtung innerhalb des 50-Grad-Kegels liegt.
5. Der Strassenverlauf ausserhalb des Rand-Paddings bleibt unveraendert.
6. Parallele Strassen am Rand werden nicht korrigiert.
7. Ueber den Rand hinaus erkannte Artefakte werden nicht als ausserhalb liegender Graphteil uebernommen.
8. Die bestehende Transitionlogik bleibt kompatibel, weil Rand-Endpunkte weiterhin echte Graph-Endpunkte am Tabellenrand sind.
9. `./gradlew compileKotlinJvm` laeuft erfolgreich.

## Testhinweis fuer spaetere Stage

In der ersten Umsetzung sollen keine Tests gebaut werden.

Fuer eine spaetere Stage waeren sinnvolle Tests:

- `levelZeroRoadNearLeftEdgeIsStraightened`
- `levelZeroRoadNearRightEdgeIsStraightened`
- `levelZeroRoadNearTopEdgeIsStraightened`
- `levelZeroRoadNearBottomEdgeIsStraightened`
- `parallelRoadNearEdgeIsIgnored`
- `levelOneAndLevelTwoAreUnchanged`
- `pointsOutsideEdgePaddingAreUnchanged`

Diese Tests koennen als schnelle Unit-Tests auf `RoadPoint`-Segmentlisten gebaut werden. End-to-End-Tests mit OpenCV-Testbildern sind fuer die erste Version nicht erforderlich.

## Risiken

- Wenn das Padding zu gross ist, werden echte Verlaeufe nahe am Rand zu stark begradigt.
- Wenn der Winkelkegel zu gross ist, koennen schraeg laufende Strassen zu stark orthogonalisiert werden.
- Wenn der Winkelkegel zu klein ist, bleiben echte Randstrassen unkorrigiert.
- `bridgeSegmentGaps` kann nach der Korrektur neue Verbindungen erzeugen; das muss nach der Implementierung manuell geprueft werden.

## Offene Beobachtung nach Implementierung

Nach der Umsetzung sollte mit echter Kamera geprueft werden:

- Tritt der grosse rote Punkt weiterhin im HSV-/Maskenbild auf?
- Falls ja: Kommt er trotzdem nicht mehr als Knick in den Graph?
- Funktionieren Rand-Transitions weiterhin wie erwartet?
- Reichen `3.0 cm` Padding und `50.0 Grad` Kegel fuer den realen Tisch?
