# Android 1444: szkic, front domu, pomieszczenia ze zdjęcia, woda w dołkach

## Co jest

- **Szkic gotowego domu.** Ten sam dom i te same polecenia co w widoku z góry, rysowane jak na papierze (`SketchPaper`).
- **Zatwierdzanie po analizie linku.** Szkice kolejnych kondygnacji, potem krok „Front i dach”, potem budowa. Każdy szkic da się poprawić.
- **Front.** Cel edycji `front:<strona>`: gładka ściana, gruba rama, głęboka rama, pasy pod dachem, portal, zadaszenie na słupach.
  Okap: bez, zwykły, szeroki z podbitką (`RoofPlane.soffitMaterialId`). Kształt, pokrycie i kolor dachu w tym samym panelu.
- **Pomieszczenia na rzucie ze zdjęcia** (`SketchRooms`). Ściana, która kończy się przed inną, jest przedłużana przez przerwę z drzwiami
  (do 1,6 m) albo przejściem (do 2,4 m). Zostaje tylko to, co naprawdę rozdziela dwa pomieszczenia. Wynik to zwykłe ściany i otwory.
- **Schody i piętro.** Schody przy jedynym rzucie dodają piętro. Piętro dostaje drugi rzut ze zdjęcia albo kopię ścian z dołu.
- **Woda.** Przyczyna: kałuże powstawały z szumu, a spadek je usuwał, więc w dołku nigdy nie stały. Teraz liczony jest poziom,
  przy którym woda wypływa z zagłębienia, i dołek wypełnia się od dna, najwyżej na 45 cm. Szerokie fałdy działki zostają losowe.

## Czego nie ma

- Portal i słupy odmawiają, gdy stoi im na drodze okno przez dwie kondygnacje albo otwór w narożniku.
- Schodów nie dodaje się jeszcze w gotowym domu, tylko w szkicu nowego.
- Woda w głębokim dołku jest powierzchnią na gruncie, nie osobną bryłą.

## Sprawdzenie

Zgodnie z decyzją OWNER-a tylko testy zmienionych części: fronty i okapy (20), szkic i pomieszczenia, teren, kałuże, sesja edycji,
kontrola typów, kompilacja. Nowych ekranów nie obejrzano: na emulatorze dom nie wczytał się przed przerwaniem próby
(scenariusz `paper` w `LookTest` czeka na uruchomienie). Pierwsze obejrzenie ekranów należy do OWNER-a.
