# Android 1443 — budowa w kolejności, bez migotania i zacięć

Zgłoszenie OWNER-a po 1442 (nagranie i cztery zrzuty): przy wylewkach i fundamentach coś miga, jakby nakładała się półprzezroczysta
warstwa; deski idą po betonie; zbrojenie jest za cienkie i powinno pojawiać się gotowe; na końcu, przy dachu, obraz się zacina.

## Przyczyny

- **Półprzezroczysta warstwa, dosłownie.** Strefy pokoi to barwa o kryciu około 20%. Przy budowie kładły się na świeżą płytę i świeży strop
  na oczach patrzącego: szary beton nagle beżowiał. Zauważone dopiero na klatkach budowy z emulatora.
- **Płyta podnoszona przez ziemię.** Płyta na gruncie (i taras) wyrastała z ziemi w górę. Ziemia jest nierówna, więc przez
  kilkanaście klatek beton przebijał ją plamami, które co klatkę zmieniały kształt. To najpewniejsze źródło migotania na nagraniu.
- **Poświata.** Każdy przybywający element świecił przez chwilę od środka. Na małej rzeczy był to błysk, na całej
  płycie i na podłogach pokoi — jasna zasłona, która gasła. Trzecią taką warstwą była ciemna ziemia zasypki, która znikała nagle.
- **Smugi na starcie wykopu.** Pokrywa wykopu rosła razem z głębokością, więc na początku leżała kilka milimetrów nad ziemią
  i obie powierzchnie walczyły o te same piksele.
- **Podłogi przed stropem.** Podłogi pokoi należały do etapu ścian, więc te z piętra przylatywały z boku, zanim był strop.
- **Deski po betonie.** Płyta na gruncie miała własne deski i siatkę, a zaczynała się przy otwartym wykopie. Szalunek ław miał
  łaty w poprzek, a po zalaniu odlatywał górą nad betonem. Ocieplenie też nadlatywało z góry.
- **Migotanie stali.** Pręty 16–26 mm co 20 cm są na ekranie cieńsze od piksela.
- **Zacięcie na końcu.** Ekran schodził do 30 klatek w chwili, gdy przelot kamery się kończył, a dach jeszcze powstawał.
  Modele wszystkich krzewów szły do karty graficznej w jednej klatce, a programy ogrodzenia, trawnika i łąki powstawały dopiero
  w klatce, która je pierwszy raz pokazywała.
  Obraz skoszonej trawy liczył się w całości cztery razy na sekundę, a materiał ptaków powstawał przy pierwszym przelocie.

## Zmiany

- Kolejność: wykop → deski od strony domu, potem zewnętrzne → gotowe zbrojenie → jedno zalanie → deski opadają obok betonu →
  ocieplenie → zasypka → płyta → ściany → strop → podłogi i ściany piętra.
- `ObjectLift`: nic się nie świeci; dźwięki biorą chwilę położenia z drogi, która została elementowi.
- `BuildSite`, `FloorCast`, `RoofSlab`: bez łat nad betonem; pręty 40–50 mm, siatka co 40 cm, zbrojenie i ocieplenie w całości.
  Płyta na gruncie nie ma desek ani siatki. Rozdeskowanie stropu schodzi w dół.
- `Entrance.zonesLast`: strefy pokoi przychodzą z ostatnim etapem, gdy dom jest przykryty.
- `BuildStages`: pokrywa wykopu ma stałą wysokość, a dno zaczyna w kolorze otoczenia i ciemnieje z głębokością.
- Płyta na gruncie rusza, gdy wykop jest zasypany, bez przerwy nad gołą ziemią, i nie sprężynuje.
- `MowerRoute.cut`: ósma część obrazu na klatkę, wynik identyczny (test).
- `LiftKind.SPREAD` i `BuildStages.Piece.spread`: to, co leży w ziemi, rozlewa się od środka do krawędzi i ma od razu pełną grubość.
  Stropy na deskach nadal rosną w górę (`RISE`).
- `SiteMotion`: zasypka kończy się przed płytą, a ziemia wyrównuje kolor z otoczeniem (`soil.mat`, `trodden`).
- `StageProjection.overFloor`: podłogi piętra przychodzą po stropie.
- Pełna częstotliwość ekranu, dopóki cokolwiek powstaje. Programy ogrodu kompilują się w tle w czasie budowy, a modele roślin
  idą do karty po jednym na klatkę, a same rośliny po sześć.

## Zatrzymany deszcz, śnieg, pies i robot

Drugie zgłoszenie do tej samej wersji: krople i płatki stoją na ekranie jak nałożony obraz, pies nie chodzi, robot nie jeździ.

- **Przyczyna.** Ruch ogrodu liczył zegar domu, a ten stał przy każdej blokadzie: telefon lekko ciepły (stan `MODERATE`),
  oszczędzanie baterii, otwarty panel lub menu, dłuższy czas bez dotyku. Warstwa opadu miała te same warunki, ale zatrzymana rysowała
  się dalej. Która z blokad zadziałała u OWNER-a, nie da się stąd ustalić; poprawka obejmuje wszystkie.
- **Zmiana.** `GardenClock`: osobny zegar psa, robota, ptaków, wiatru, wody i kałuż. Blokady oszczędzające go nie zatrzymują, tylko
  zmniejszają liczbę klatek (co 60 ms zamiast co 32 ms), przy tej samej prędkości ruchu. Kołysanie kamery, obrót i samoczynne
  otwieranie okien nadal stoją na tych blokadach.
- Ogród staje tylko wtedy, gdy OWNER wyłączy ożywienie, system ma wyłączone animacje albo telefon jest gorący (stan `SEVERE`), a także
  przy edycji domu po kilku sekundach bez dotyku (ustalenie z 1439). Opadu, który stoi, aplikacja nie rysuje wcale.
- **Koszt.** Dom zostawiony sam rysuje się teraz dalej, około 16 razy na sekundę, zamiast wcale.

## Sprawdzenia

- Testy jednostkowe: 1415, 0 błędów, 3 pominięte. Lint: 0 błędów, 84 ostrzeżenia (jak wcześniej). Testy architektury: 339 dobrych,
  19 znanych niepowodzeń, te same co przed zmianą. Kod wspólny kompiluje się dla iOS.
- Emulator, klatka po klatce co 200 ms zegara domu: kolejność budowy, brak beżowej warstwy na płycie i stropie, zbrojenie widoczne na stropie
  pod dachem, płyta rozlewa się bez plam.
- Emulator, ogród w deszczu: zegar idzie, gdy dom jest zostawiony sam i gdy telefon jest ciepły (stan wymuszony), staje przy gorącym
  i rusza znów po ochłodzeniu. Na dwóch zrzutach pies jest w innym miejscu, krople także. Robota na zrzutach nie widać; korzysta z tego samego zegara.
- Przycięcie przy dachu: sadzenie ogrodu w jednej klatce spadło z 2326 ms do najwyżej 64 ms pracy procesora (emulator). Pierwsze narysowanie gotowego
  ogrodu nadal jest najcięższą klatką; na telefonie nie zostało zmierzone.
