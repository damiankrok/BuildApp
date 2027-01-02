# BuildApp — project status

> Operational file. Updated at the end of every stage by the implementation
> agent. The external orchestrator owns long-term direction; this file records
> what actually exists.

> **Stage-report convention (from BUILDPLAN-ANALYZER-005G, preferred for every future stage).** The complete report
> is committed to `stage-reports/STAGE_<ID>.md` (with its artifacts under `stage-reports/artifacts/`); the chat
> handoff to the coordinator is only the short block — `STAGE`, `VERDICT`, `BRANCH`, `HEAD`, `CI`, `FULL_REPORT`,
> `TOP_RECOMMENDATION`, `ADOPT_NEXT`, `IMPORTANT_REJECT/DEFER`, `NEXT_STEP`, `FINAL_TOKEN` — at most about twelve
> lines. The full report is never pasted into chat.

## Current summary (read first)

- **iPhone, odłożony przez OWNER-a**. `apps/ios`: ten sam kod aplikacji kompiluje się dla iOS, dom rysuje Filament przez Metal, silnik edycji działa w ukrytej
  stronie (ostatnia kompilacja przy 1443). Całej aplikacji jeszcze nie zbudowano ani nie uruchomiono, bo potrzebny jest Mac. Opis i stan: `docs/IOS.md`.
- **Android 1444**. Dom edytuje się także jako szkic na papierze: „Szkic | Z góry | Cały dom”. Po analizie linku najpierw są szkice
  pięter do zatwierdzenia lub poprawienia, potem front i dach, na końcu budowa. Front ma sześć form, okap trzy, także na gotowym domu.
  Rzut ze zdjęcia dostaje drzwi i przejścia tam, gdzie kończą się ściany, więc dzieli się na pomieszczenia; każde ma kolor i pole.
  Schody można wstawić przy jednym rzucie (piętro powstaje samo), a piętro ma własny rzut ze zdjęcia albo ściany z dołu.
  Deszcz zbiera się w wyrzeźbionych dołkach. Raport: `stage-reports/MARCOWKI_ANDROID_1444_SZKIC_I_FRONT.md`.
- **Android 1443**. Budowa idzie w kolejności: wykop, szalunek, gotowe zbrojenie, zalanie, rozdeskowanie, ocieplenie, zasypka, płyta,
  ściany, strop, piętro. Nic się nie rozświetla przy pojawianiu, nad betonem nie ma desek, stal jest grubsza. Ekran trzyma pełną
  częstotliwość do końca budowy, a ogród przygotowuje się w tle. iPhone odłożony decyzją OWNER-a.
  Deszcz, śnieg, pies i robot mają własny zegar: ciepły telefon, oszczędzanie baterii, otwarty panel i dom zostawiony sam
  zwalniają rysowanie ogrodu, już go nie zatrzymują.
  Raport: `stage-reports/MARCOWKI_ANDROID_1443_KOLEJNOSC_BUDOWY.md`.
- **Android 1442**. Edycja otwiera się na całym domu, od zewnątrz; „Z góry” zostaje jako wybór, który aplikacja pamięta, a element
  przytrzymany na domu zawsze edytuje się tam, gdzie go widać. Chodnik wychodzi na wprost drzwi także wtedy, gdy po edycji rama albo
  inna część domu sięga dalej niż taras, jeśli nic nie stoi mu na drodze.
- **Android 1441**. Każdy wymiar z panelu ma uchwyt na modelu. Dotknięta płaska powierzchnia, także nowo powstała, podświetla się
  i daje się ciągnąć własną strzałką. Spód ściany ramy schodzi do spodu balkonu, więc ząb obok niego znika. Belka łączy się z bokiem
  balkonu także wtedy, gdy trafia w niego tylko częścią czoła. Gizmo ma trzy strzałki i kwadraty dla dwóch kierunków naraz.
  Raport: `stage-reports/MARCOWKI_ANDROID_1441_KAZDA_POWIERZCHNIA.md`.
- **Android 1440**. Przy uchwytach nie ma okienek z liczbami, dolny panel zsuwa się do czterech zakładek, a „Przyciągaj” stoi nad
  nim. Koniec belki docina się do skośnego boku balkonu, płyty lub ściany i przylega całą powierzchnią. Dwa elementy tego samego
  rodzaju można połączyć w parę symetryczną. Kominy trzymają wysokość ponad dachem. Szum trawy, ziemi, śniegu, kurzu i murów liczy
  się na liczbach całkowitych, a zieleń bierze zróżnicowanie z wygenerowanej mapy. Zapis zmiany nie przelicza ani nie
  spisuje od nowa brył, które się nie zmieniły. Raport: `stage-reports/MARCOWKI_ANDROID_1440_SPOKOJNY_EKRAN.md`.
- **Android 1439**. Pas nad garażem jest osobną belką, którą wydłuża się w lewo po odsunięciu balkonu. Okładziny i ciemne pola
  są częścią powierzchni ściany, a nie płytkami przed nią; czoło belki zniknęło z rogu garażu. Silnik edycji liczy tylko to, co
  się zmieniło, a w czasie edycji obraz idzie najwyżej 60 razy na sekundę.
  [Jedna rzecz to jeden element](stage-reports/MARCOWKI_ANDROID_1439_JEDNA_RZECZ.md).
- **Android 1438**. Każdy element w każdą stronę: balkon i taras mają osobne boki i rogi, obracają się i zaokrąglają,
  „Połączenie” łączy płytę z drugą płytą, płaskim dachem albo ścianą. Ściana wewnętrzna się pochyla, komin i pergola się
  obracają, okno dachowe i lukarna mają osobne boki, a balkon skręca się ze ścianą.
  [W każdą stronę](stage-reports/MARCOWKI_ANDROID_1438_W_KAZDA_STRONE.md).
- **Android 1437**. Edycja domu porusza się płynnie: ciągnięcie, puszczenie, odmowa, cofnięcie, dodanie i usunięcie
  prowadzą element na sprężynie, a nowy kolor i materiał rozlewają się od miejsca dotyku. Obrys i uchwyty idą razem
  z elementem, a zmiana koloru nie czeka na przeliczenie ogrodu i świateł.
  [Płynna edycja](stage-reports/MARCOWKI_ANDROID_1437_PLYNNA_EDYCJA.md).
- **Android 1436**. Dotknięcie pasa nad garażem, filara albo frontu balkonu zaznacza całą płaszczyznę ściany jednym obrysem i maluje ją naraz. Materiał dachu zmienia prawdziwe pokrycie (dachówka płaska i falista, blacha na rąbek, blacha trapezowa, papa) i układa je na oczach.
  [Powierzchnie i pokrycia](stage-reports/MARCOWKI_ANDROID_1436_POWIERZCHNIE_POKRYCIA.md).

- **Android 1435**. Ściana jest jedną powierzchnią: „Cała elewacja” maluje całą płaszczyznę, „Wydziel część” po przytrzymaniu daje jej fragmentowi własny kształt, kolor i materiał. Bez przerywanych linii na stykach ścian. Balkon do wysunięcia, okna i drzwi także w pionie, deska okapowa idzie za dachem. Gwarancje i przeglądy w wyglądzie „Dodaj koszt”, przy przytrzymanym elemencie, z plikami. Przeliczony dom pamiętany między uruchomieniami. Mocniejsze rzeźbienie, trawa bez placków i odświeżana po przesunięciach.
  [Ściana, ruch, gwarancje](stage-reports/MARCOWKI_ANDROID_1435_SCIANA_RUCH_GWARANCJE.md).

- **Android 1434**. „Materiały” w edycji: dotknięcie elementu i kolor albo materiał z fakturą, na część, bok albo cały dom. Balustrada wydłużana na boki. Zdjęcie leży na ścianie w zaznaczonych rogach zamiast znacznika. Początek ścieżki i podjazdu ustawiany ręcznie. Rzeźbienie działki (napełnij, zbierz, wygładź), nierówny teren do wyłączenia, wyrównanie razem z ogrodem. Trawa i rośliny od wiatru z pogody, ślad koszenia, nowy robot i jego trasa. Lepszy odczyt rzutu ze zdjęcia. Koniec postoju na 96%.
  [Materiały, teren, zdjęcia](stage-reports/MARCOWKI_ANDROID_1434_MATERIALY_TEREN_ZDJECIA.md).

- **Android 1433**. Edycja bez szukania: jeden rząd słów i dwa pola nad palcem, rama szczytu rozdzielona na nogi, ściana na zewnątrz domu. Ławy lane raz w szerszym szalunku, strop ze zbrojeniem, wyrównanie terenu jako etap, nadproża w jednym kawałku. Trawnik ze źdźbeł, robot koszący ze stacją, nowe wodospady i zamieszkałe wyspy w oddali. Raport kosztów PDF z paragonami, gwarancje i przeglądy, przewodnik pierwszego uruchomienia, dom gotowy na karcie graficznej przed wejściem. [Raport](stage-reports/MARCOWKI_ANDROID_1433_EDYCJA_TRAWNIK_WODOSPADY.md).
- **Android 1432**. Naprawiony silnik edycji: od 1430 Android nie wczytywał jego biblioteki, więc edycja, szkic i odczyt rzutu nie działały na telefonie. Dach na obrysie z wcięciami i skosami, słupy pod kątem łączone z dachem, ramą, ścianą, belką lub płytą, noga ramy szczytowej do usunięcia. „Dodaj dom” na jednym szkle. Po przytrzymaniu ściany: „Dodaj koszt” i „Dodaj zdjęcie” (też wklejone). Dom poglądowy: „Dom w Mystkowie”.
  [Silnik i przytrzymanie](stage-reports/MARCOWKI_ANDROID_1432_SILNIK_I_PRZYTRZYMANIE.md).

- **Android 1431**. Dom z samego szkicu albo ze zdjęcia rzutu parteru, z dachem do wyboru. W aplikacji jeden dom poglądowy. W edycji: rogi domu i okien ciągnięte osobno, obracanie ścian zewnętrznych, słupów i belek, pochylanie słupów, a dom zmienia się na żywo także w 3D.
  [Szkic i rogi](stage-reports/MARCOWKI_ANDROID_1431_SZKIC_I_ROGI.md).

- **Android 1430**. Z długiej ściany można usunąć tylko kawałek, np. przy jednym pomieszczeniu. Kopia wszystkich danych do jednego pliku i z powrotem, lista licencji. Pod sklep: Android 16, nowy silnik JavaScript (Node 26), osobne wydanie z własnym podpisem i bez narzędzi deweloperskich.
  [Kawałek ściany i kopia danych](stage-reports/MARCOWKI_ANDROID_1430_KAWALEK_SCIANY.md).

- **Android 1429**. Edycja z góry na prawdziwym domu zamiast osobnego rzutu: dach znika, kamera staje nad piętrem, a ścianę ciągnie się palcem w poprzek za dowolne miejsce. Metraże zmieniają się na podłodze, a przeszkoda zatrzymuje ścianę zamiast ją cofać.
  [Z góry i audyt edycji](stage-reports/MARCOWKI_ANDROID_1429_Z_GORY.md).

- **Android 1428**. Edycja domu na rzucie: ściany, okna i drzwi przesuwa się palcem, metraż pokoju można wpisać, ściankę narysować jednym ruchem. Lista zmian względem projektu oraz PDF i DXF do wysłania projektantowi.
  [Rzut i pliki dla projektanta](stage-reports/MARCOWKI_ANDROID_1428_RZUT.md).

- **Android 1427**. Widok „Parter” kończy dom na podłodze piętra (ramy szczytów i kominy są ucięte). Podjazd i ścieżka robią falę po dotknięciu i przy odśnieżaniu.
  [Parter i kostka](stage-reports/MARCOWKI_ANDROID_1427_PARTER_KOSTKA.md).

- **Android 1426**. Bez powiadomień o kosztach i zdjęciach; pusta księga otwiera statystyki zamiast czarnego panelu. Ściany kończą się na stropie pod dachem, a na poddasze prowadzą otwierane schody składane.
  [Poddasze i powiadomienia](stage-reports/MARCOWKI_ANDROID_1426_PODDASZE.md).

- **Android 1425**. Stropy lane: między kondygnacjami i pod dachem (skosy i płaski środek ze strychem nad nim), ze stemplami, deskami i zbrojeniem. Statystyki jako bryły na trawniku i w pokojach, widoczny przycisk, przykładowa budowa bez zapisu i „Jak rósł dom” po miesiącach.
  [Stropy i statystyki](stage-reports/MARCOWKI_ANDROID_1425_STROP_STATYSTYKI.md).

- **Android 1424**. Fundamenty jak na budowie: rowy pod ścianami zamiast jednego dołu (ziemia w pokojach zostaje), zbrojenie, lane ławy i ściany betonowe w szalunku. Ściany domu układane z pojedynczych pustaków, na końcu tynk od ziemi w górę; sama budowa mieści się nadal w 7 s.
  [Fundamenty i pustaki](stage-reports/MARCOWKI_ANDROID_1424_BUDOWA.md).

- **Android 1423**. Prawdziwe złącza dachu, liczone z powierzchni, które się stykają, więc wychodzą wszędzie, gdzie stanie jaskółka: dachówki cięte dokładnie na koszu i przy otworach, blacha w koszach, pas i fartuch wokół jaskółek i kominów, blacha pod dachówkami przy okapach.
  [Złącza dachu](stage-reports/MARCOWKI_ANDROID_1423_ZLACZA.md).

- **Android 1422**. Dotknięcie podjazdu, ścieżki i tarasu odśnieża je; śnieg spada z wyspy albo w kupkę obok. Więcej śniegu i pyłu z dachu zależnie od grubości warstwy. Śnieg nie zwisa już przed oknem jaskółki. Trawnik bez pasów, kałuże po każdym deszczu gdzie indziej.
  Teren działki można kształtować: punkty i boki w górę i w dół, własne górki, pas gruntu za płotem; pod domem zostaje płasko. Na skarpie inna trawa i inna ziemia.
  [Odśnieżanie](stage-reports/MARCOWKI_ANDROID_1422_SNIEG.md) · [Teren](stage-reports/MARCOWKI_ANDROID_1422_TEREN.md).

- **Android 1421**. Gizmo 3D w środku elementu z trzema narzędziami: Przesuń, Skaluj, Obróć. Ściany pod dowolnym kątem i obracanie ścianek działowych, wolnostojących, schodów i nachylenia dachu.
  Uchwyty działki stoją na ogrodzeniu. Dotknięcie dachówek wybiera dach. Ptaki brzmią z miejsca, w którym są, a taras faluje po dotknięciu jak dach.
  [Gizmo i ściany pod kątem](stage-reports/MARCOWKI_ANDROID_1421_GIZMO.md).

- **Android 1420**. Etap ustawiony ręcznie zostaje; „Gotowy dom” pokazuje cały model na każdym etapie. Dotknięcie wybiera cały bok domu (`face:`), nie ścianę jednej kondygnacji.
  Ścianka działowa zaczyna się na dotkniętej ścianie i może kończyć się w środku pokoju. Okna i dach idą wzdłuż skosu i prostopadle do niego, uchwyty mają dwa układy (wzdłuż skosu / poziomo i pionowo).
  Ściany dosunięte do siebie stykają się, a podłoga zamyka się po usuniętym elemencie. Start zawsze w wyglądzie kinowym, w słoneczne południe.
  [Etap, ściany i uchwyty](stage-reports/MARCOWKI_ANDROID_1420_EDYCJA.md).

- **Android 1419**. Tablica kosztów: cała księga na jednym ekranie, zawężanie dotknięciem i tabela pomieszczenia × kategorie; szybsze dodawanie kosztu. Chmury pod wyspą falują i kłębią się z wiatrem.
  Płynność chmur na telefonie pozostaje do sprawdzenia. [Tablica i chmury](stage-reports/MARCOWKI_ANDROID_1419_KOSZTY.md).

- **Android 1418**. Edycja całego domu na modelu semantycznym: ściany, okna, drzwi, dachy, jaskółki, tarasy, słupy, stelaże, kolory i materiały.
  Palec → polecenie → sprawdzony model → kompilator → podmiana domu bez wczytywania od nowa ([kontrakt](docs/HOUSE_EDITING.md)). Zdjęcia przypięte do elementów, dźwięki, ptaki,
  pogoda łączona, nowa trawa, ziemia i błoto, działka o dowolnych narożnikach.
  Silnik edycji na emulatorze x86_64 nie działa (błąd emulowanego procesora w Node), więc w aplikacji oglądano go z silnikiem uruchomionym obok; start silnika na telefonie arm64 pozostaje do potwierdzenia.
  Przeszło 1212 testów JVM i 74 testy silnika. W aplikacji obejrzano: ciągnięcie ściany, wpisany wymiar, dodanie okna i jaskółki, cofnięcie, zapis po ponownej instalacji, śnieg w słońcu, narożnik działki.
  [Uruchomienie](stage-reports/MARCOWKI_ANDROID_1418_RUNTIME.md) · [Ekran](stage-reports/MARCOWKI_ANDROID_1418_EKRAN.md) · [Ściany](stage-reports/MARCOWKI_ANDROID_1418_WALLS.md) · [Dachy](stage-reports/MARCOWKI_ANDROID_1418_ROOFS.md) · [Zdjęcia](stage-reports/MARCOWKI_ANDROID_1418_PHOTOS.md) · [Dźwięki](stage-reports/MARCOWKI_ANDROID_1418_SOUND.md) · [Pogoda](stage-reports/MARCOWKI_ANDROID_1418_POGODA.md) · [Ziemia](stage-reports/MARCOWKI_ANDROID_1418_GROUND.md) · [Działka](stage-reports/MARCOWKI_ANDROID_1418_DZIALKA.md).

- **Android 1417**. Brzeg działki przechodzi w wyspę: trawa zawija się przez krawędź, pod nią pas ziemi i skała (`Brow`, `BrowEarth`).
  Osiem wyglądów domu w dolnym panelu między kosztem a etapami; kategorie wyglądów i strona „Wygląd modelu" usunięte.
  Przeszło 1008 testów JVM. Na emulatorze Androida 10 obejrzano drogę panelu, zmianę wyglądów i brzeg od dołu.
  Płynność i rozmycie szkła na telefonie pozostają do sprawdzenia.
  [Brzeg działki](stage-reports/MARCOWKI_ANDROID_1417_BRZEG.md) · [Wybór wyglądu](stage-reports/MARCOWKI_ANDROID_1417_WYGLAD.md).

- **Android 1416, rewizja `9256bb88`**. Śnieg jako bryła, fala dachu wyrzucająca śnieg i wodę, mokre powierzchnie i kałuże, nowe góry i chmury, pogoda z oficjalnych pomiarów.
  Pogody na żywo nie obejrzano w aplikacji (emulator bez internetu); odczyt danych sprawdzono poza nią.
  [Śnieg](stage-reports/MARCOWKI_ANDROID_1416_SNIEG.md) · [Deszcz](stage-reports/MARCOWKI_ANDROID_1416_DESZCZ.md) · [Pogoda i góry](stage-reports/MARCOWKI_ANDROID_1416_POGODA_I_GORY.md).

- **Android 1411, rewizja `0c95f843`**. Poprawiony start trybu kinowego z 1409, gęstsze chmury, dalekie sylwetki i budowa ogrodzenia z wersji 1410. Soczewka 156 dp obejmuje też statystyki i formularz kosztu.
  Przeszły 804 testy JVM. Na emulatorze Androida 13 działały start kinowy i dotyk menu. Formularz i statystyki sprawdzono w widoku liniowym.
  Otwarte pozostają dwa przypadki braku odpowiedzi na emulatorze przy dodawaniu kosztu i wznawianiu podczas ładowania.
  [Próby uruchomienia, animacji i dotyku](stage-reports/MARCOWKI_ANDROID_1411.md).

- **Android 1409, rewizja `39cae724`**. Ciągła warstwa chmur, 42 skalne szczyty i wodospady wypływające ze skał.
  Uchwyt wchodzi w górną krawędź panelu. Dotyk szkła uruchamia lokalną soczewkę na Androidzie 13 i nowszym.
  Przeszło 801 testów JVM. Zweryfikowano 2430 wariantów działki. Płynność na telefonie pozostaje do sprawdzenia.
  [Opis zmian i próby techniczne](stage-reports/MARCOWKI_ANDROID_1409.md).

- **Android 1408, rewizja `afda4bf`**. Klawiatura kwoty w formularzu, pasek ładowania w logo, trzy warstwy chmur i wodospady.
  Przytrzymanie brzegu otwiera edycję granic. Po zdjęciu dachu pozostają pas nad garażem i ogrodzenie.
  Przeszło 799 testów JVM. Sprawdzono 2430 konfiguracji działki. Ocena płynności i obrazu na telefonie pozostaje otwarta.
  [Audyt wcześniejszych próśb, obsługa i weryfikacja pakietu](stage-reports/MARCOWKI_ANDROID_1408.md).

- **Android 1407, rewizja `eecb2b8`**. Trzy widoki pod ⋮, wysuwane etapy i statystyki otwierane kwotą.
  Dom powstaje na gotowej wyspie do zapisanego etapu. Dotknięcie dachu uruchamia falę. Tryb kinowy ma chmury pod wyspą i fazy Księżyca.
  Przeszło 789 testów JVM. Sprawdzono filtry Marcówek i 17 etapów. Weryfikacja dotyku i grafiki na telefonie pozostaje otwarta.
  [Opis sterowania, testów i podpisanego pakietu](stage-reports/MARCOWKI_ANDROID_1407.md).

- **Android 1406, rewizja `9f6a62a`**. Domyślne szkło GPU na Androidzie 12+, stabilne logo, jasne i nocne panele, oś etapów bez tła.
  Działka ma proceduralną skalistą podstawę, kinowe niebo z chmurami i dwa niezależne suwaki mocy oświetlenia.
  Przeszły 783 testy JVM. Sprawdzono 1350 konfiguracji działki. Test na telefonie pozostaje otwarty.
  [Audyt, pomiary, suma SHA-256 i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1406.md).

- **Android 1405, rewizja `e7ce70e`**. Jedna szuflada wyglądu pod logo, regulacja ogrodzenia do 0 m, łagodniejszy kinkiet i wygaszanie światła pod stropem garażu.
  Równe podziały kosztów liczone w groszach, widoczny rodzaj i etap, wyszukiwanie kategorii i ochrona historii wpisów.
  Przeszło 776 testów, 3 pominięto. Lint zgłosił 0 błędów i 13 ostrzeżeń. Sprawdzono 1350 układów działek i kod shadera na programowym OpenGL. Pełny render na telefonie pozostaje do sprawdzenia.
  [Audyt kosztów, wyniki, suma SHA-256 i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1405.md).

- **Android 1404, rewizja `31066eb`**. Marcówki mają edytor działki, ogrodzenie, przesuwną bramę, podjazd, kolor światła, barierkę przy schodach, śnieg i dym obliczany na GPU.
  Oświetlenie wnętrz uwzględnia obrysy pomieszczeń. W 1404 poprawiono odczyt zmienionych granic i kontrast dymu.
  Przeszło 759 testów, 3 pominięto. Lint zgłosił 0 błędów. Na emulatorze Androida 13 sprawdzono 1403. Wydajność na telefonie pozostaje do zmierzenia.
  [Raport, suma SHA-256 i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1404.md).

- **Android 1402, rewizja `2b897a4`**. Po zmroku lampy oświetlają również zamknięte pokoje. Od środka szyby pokazują ogród, a ciepły odblask od zewnątrz słabnie przy otwieraniu.
  Oświetlenie elewacji korzysta ze wspólnej mapy obu kondygnacji i ośmiu grup opraw. Fala dachówek odsłania ciepłe prześwity.
  Testy JVM i lint przeszły. Ocena na telefonie pozostaje otwarta.
  [Raport i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1402.md).

- **Android 1401, rewizja `8282a33`**. Po zmroku widać światło pod skosami drewnianego szczytu, przy wejściu, garażu, ścieżce i drzewach.
  „Żywy dom” porusza dachówkami. Menu opisuje działanie szkła pod panelami.
  Testy JVM i lint przeszły. Ocena jasności i płynności na telefonie pozostaje otwarta.
  [Raport i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1401.md).

- **Android 1400, rewizja `f1a1e0e`**. Oświetlenie wnętrz reaguje na odsłonięcie piętra i rozbiórkę dachu.
  W trybie „Telefon” pozycje słońca i księżyca wynikają z czasu i miejsca obserwacji.
  Testy JVM i lint przeszły. Ocena jasności i płynności na urządzeniu pozostaje otwarta.
  [Raport i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1400.md).

- **Android 1399, rewizja `4f40ab0`**. Po akceptacji prototypu Marcówek wprowadzono w Compose i Filamencie dolny panel kosztów,
  skróty stylów, wykresy na podłogach, oświetlenie przy szybach i opcjonalne odczyty pogody ze stacji.
  Zbudowano APK aktualizujące 1398. Testy jednostkowe i lint przeszły. Ocena zachowania i wydajności na urządzeniu pozostaje otwarta.
  [Raport i instrukcja sprawdzenia](stage-reports/MARCOWKI_ANDROID_1399.md).

- **Stage H1 (2026-12-15, branch `h1-house-switcher` from main 92da9155, not merged, not pushed; APK 1397 built): the
  house pill carries the app's logo and grows into a glass list of houses with adding a house by link inline.**
  OWNER: "Improve the place where you add a link and the list of houses. In the top-left corner, by the house name,
  the app's logo, and then the glass list of houses slides out."
  - Before (main, emulator-5570 411 × 914 dp): the pill had a house outline icon; a tap opened an opaque bottom sheet
    (six house rows of up to three lines, a "Dodaj dom z linku" outline button that left the house for the full
    analysis screen, "Ten dom" rows). Screens `h1/before-*.png`.
  - Pill (`ui/HouseWorkspace.kt` `HousePill`/`HousePillRow`): the house icon replaced by `AppLogo` (`ui/HouseSwitcher.kt`):
    the OWNER's mark drawn from `ui/brand` vector layers on its own 28 dp night-blue tile (as on the launcher; the
    white-and-warm mark does not read on light glass by itself), rasterised once per size. Name, "Demo" badge,
    chevron, guest-mode long press, TalkBack kind unchanged; in guest mode a tap still does nothing.
  - House list (`ui/HouseSwitcher.kt`, `ui/Dock.kt`): the pill's glass grows into the list — `MorphSurface` gained a
    hanging path (`PanelFrame.hangs`, `growOf(p, hangs)`, `tileCorner`), the dock's springs, a cut with animations off.
    Frame by arithmetic (`SwitcherLayout`): from the pill's top-left, width min(space, 420 dp), down to the dock's row,
    ≤ 640 dp, above the keyboard. Modal: light shade that takes the gesture and closes, Back closes first, chrome under
    it out of TalkBack's tree, the header capsule and pills fade out with the morph (one glass layer). Head outside the
    scroll (logo, "Domy na tym telefonie", chevron up); houses (60 dp rows, two-line title, one muted status line;
    open one: mint check, heavier title, "otwarty"; brought into view on open) and the gallery row scroll, faded at
    both cuts; at the foot "Dodaj dom z linku": field + "Wklej", "Więcej ›" (the analysis task: settings, details),
    "Analizuj" — the same `AnalyzerViewModel.onLinkChange` / `pasteLink` / `analyze` as the task (one validation; no
    configured analyzer → opens the task); a run in progress or failed is said under it (`AnalysisLine`); then
    "Ten dom" as three tiles (Etapy, Źródło, Koszty with the total). Asked through the shell's `Sheet.MENU`, so the
    launch extra, rotation and Back keep working; the opaque `HouseMenuSheet` now only stands in where there is no pill
    (a house that failed to load); its rows are the shared `HouseRows` / `ThisHouseRows` / `GalleryRow`.
  - `AnalyzerScreen`: the head carries the logo by the title; "Wklej" in ink. No other change.
  - Strings: added `house_open_state`, `house_open_action`, `switcher_close`, `switcher_link_placeholder`,
    `switcher_analyze`, `switcher_more`, `switcher_more_label`, `switcher_stages`, `switcher_source`; removed the unused
    `house_saved_current`, `state_not_selected`. `fadeContentBelowFold` can also fade the top cut. No new dependency.
  - Checked: Android unit tests 724 (3 skipped, 0 failed) (new `HouseSwitcherTest` 6: frame width/cap/keyboard/tiny window, hanging
    morph rest/open/monotonic, growth from the first frame, inline link entry uses the task's methods, no forked
    check); `lintDebug` 0 errors; `previewApks` 1397. On emulator-5570 (API 29, software GL, no live glass — matte
    path): pill closed, list open (font 1.0; font 1.3 with animations 0), keyboard up (font 1.0 and 1.3: the foot with
    the field stays above it), an http link refused with the task's own message, the field filled (the task's saved last link, set in its prefs
    for the capture and removed after) with "Analizuj" enabled. Screens `h1/after-*.png`.
  - NOT checked: a real phone; the API 31+ live-glass path of the list; the morph's in-between frames and timing; the
    "Wklej" button with a real clipboard (the emulator offers no clipboard tool); starting a real analysis inline
    (no network run, so no house was added); TalkBack itself; landscape; the device tests in `androidTest` that open
    the analysis task by the menu's "Dodaj dom z linku" button (that row is now the inline field; they were not run).
    The emulator's display froze twice after the keyboard appeared (host GL), so typed-text screens were read back
    through the accessibility tree. Device state restored (font 1.3, animations 1, prefs and costs from backup).

- **Local URL analysis (2026-12-14, `codex/statystyki-przekroj`, ARM64 owner test APK v11).**
  The phone build embeds OCR and image classification. Replaying six ARCHON projects produced six models, up from four. All have open questions.
  See [measurements, reproduction steps and limits](stage-reports/AUDYT_ANALIZATORA_V11.md). Performance and native runtime on a physical phone remain unverified.

- **Android usability and performance audit (2026-12-14, `codex/statystyki-przekroj`, owner test APK v10).**
  Camera gestures account for open panels. Cost entry fits large text, progress advances in one write and uncertain records are protected.
  See [audit, screenshots and verification limits](stage-reports/AUDYT_BUILDAPP_V10.md). Physical-device GPU and frame pacing remain unverified.

- **Android statistics layouts and room navigation (2026-12-13, `codex/statystyki-przekroj`, owner test APK v9).**
  Switch between a projected chart, a fixed ring and a ranked list without losing the selected room.
  Use the floor plan, arrows, a header swipe or the room picker. See [visual comparisons and test scope](stage-reports/STATYSTYKI_V9.md).
  Compose was exercised under Robolectric with simplified plan geometry. Physical-device Filament and frame pacing remain unverified.

- **Android cost entry and statistics (2026-12-13, `codex/statystyki-przekroj`, owner test APK v8).**
  Improved amount validation, split previews, draft protection, save retry and search. Place and type breakdowns
  retain exact bill portions. New costs inherit the selected statistics scope and filter. See the
  [audit and verification notes](stage-reports/AUDYT_KOSZTOW_V8.md). JVM tests and APK signing verified.
  Physical device UI and low-storage retry remain unverified.

- **House statistics and wall cutaway (2026-12-11, `codex/statystyki-przekroj`, owner test APK v3).**
  From a house, floor or room, a category or stage now opens its underlying costs and their existing editor.
  The exposed walls carry model-derived conduits. Chart drawing, camera fitting, smoke and ledger reads reuse work.
  The [performance and usability audit](stage-reports/AUDYT_STATYSTYK_I_PRZEKROJU.md) includes the measurements, model coverage and verification limits.

- **Stage K1.9 (2026-12-09, branch `k19-compact-card` from main e09a3ab4, not merged, not pushed; APK 1395 built): the
  card compacted with pictures, the plans drawn on the card's glass, the glass and the house throttled under the card.**
  OWNER on 1394 (a ~1080×2400 phone): sluggish; no storey labels; no white paper behind the plans, which may be larger
  and must belong to the card; colour only on chosen rooms; no "45 % / 55 %" row under the slider (the plan has it);
  audit what is needed every time, pictures instead of words.
  - Audit before (1394, emulator-5570 at 411 × 914 dp): every cost showed a title, an amount with its own "Kwota brutto",
    a name and a date field (56 dp each, captioned), a category field with a captioned "Drobne / akcesoria" pill, a
    captioned "Na co" segmented control with a layout button, two plans on white paper with storey names, the split
    with a "Podział kwoty" heading, "Po równo" and a per-cent row repeating the plan's badges, and a "Więcej" row. Only
    the amount, the category and the target are needed every time; the name (blank → the category), the day (today),
    "Drobne", quantity/kind/stage/note are occasional. Screens `k19/before-*.png`.
  - Card (`ui/CostEntryCard.kt`, `ui/CategoryIcons.kt`): title → the pane title (TalkBack); amount line = the figure,
    "zł brutto" and a day chip (calendar leaf + "dziś" / "wczoraj" / "8 gru"); the name one 48 dp line with its
    placeholder ("Nazwa, np. pustaki 25 cm"); the category field with its picture, up to three latest categories as
    one-tap pictures, "Drobne" as a 🔩 picture toggle (check badge when on); the list has a picture per category and no
    longer repeats the latest under its own heading; under the plans one row: "Cały dom" | "Na zewnątrz" as picture
    segments (house section, tree; check badge) and the split bar with a picture "Po równo"; no per cents under the bar
    (TalkBack: the bar's state lists each room's share and amount, actions per room); "Więcej" moved into the actions'
    row; the K1.6 stacked-plans button removed (larger plans, pinch-zoom stays). Pictures: emoji for all 22 catalogue
    categories (🧱 🔌 🚿 …; custom 🏷️), each checked with `Paint.hasGlyph`, else the receipt line icon; on the emulator
    (API 29) all render; 🔲 (drywall) read as an empty check box on the device and became 📏.
  - Plans (`ui/CostPlanView.kt`): no paper, no floor fill, no storey names (TalkBack keeps them); light ink on the glass —
    exterior walls `Ink` at real thickness, partitions #C7CED6, doors/windows #9BA5B0 thin, the window opening cut out of
    the plan's layer; chosen rooms: their colour, a dark outline and dark name, the % badge; a chosen storey: mint walls,
    halo, wash and a check badge. Half-width plans write names only (no bare areas). Two plans across the card's whole
    width (10 dp bleed, 6 dp gap), cell height by the house's proportions (≤ 230 dp). Paths made once per storey off the
    main thread (`PlanGeometry`).
  - Height at font 1.0, two rooms on two storeys, keyboard down: 767 dp (1394) → 524 dp (1395); empty card 638 → 524 dp;
    with the category list open the card still fits unscrolled; font 1.3: 524 dp, nothing stacked, no scroll. Plan cells
    ≈ 173 × 175 dp (paper with 14 dp margin and a name band) → ≈ 177 × 200 dp, drawn to a 4 dp margin (the drawing itself ≈ 30 % larger).
  - Performance (`ui/HouseBackdrop.kt`, `ui/Frost.kt`, `ui/Viewport.kt`, `render/FilamentCanvas.kt`): the copy is frozen
    under a modal pane (the "+" menu, the card) and retaken only for a camera move (K1.8 boosted it to every 80 ms); at
    rest a copy per camera move (≥ 160 ms) and at most one a second for smoke/"Żywy dom"; one background-priority frost
    thread; reused copy bitmap, pixel array, float planes and two output bitmaps (K1.8 allocated ~5 MB per copy on a
    1080 × 2400 phone); under a modal pane the house's own animations draw at most every 120 ms (they continue). The
    copy is read in the draw phase only (unchanged). GPU blur (RenderEffect, API 31+) not adopted: the frost is off the
    main thread already, its cost on a phone is a few ms by arithmetic, and the only allowed device is API 29, so a GPU
    path could not be verified here.
  - Measured on emulator-5570 (bp29, API 29, TCG software CPU, swangle software GL — every frame of the 3D costs ~1.5 s
    there, so frame times cannot show a phone's jank): 90 s with the card open, font 1.0: 1394 → 4 copies + frosts
    (copy 0.1–2 s, frost 2.3–6.9 s), 4 UI frames, main thread skipped 4 746 frames; 1395 → 0 copies, 0 UI frames
    (nothing on the card redraws), main thread skipped 4 913 frames (the emulator's software 3D still saturates it).
    Whole flow (menu → card → two rooms → category list): 1394 78 UI frames, p50 3 150 ms, 8 copies; 1395 38 UI frames,
    p50 4 100 ms, 1 copy. NOT measured: a real phone; whether the OWNER's sluggishness is gone is unverified.
  - Strings: added `costs_amount_gross`, `_name_hint`, `_date_today_short`, `_date_yesterday`, `_category_quick`,
    `_target_hint`, `_target_on_plan`, `_share_more_room`, `_share_less_room`; changed `costs_category_none` ("nie
    wybrano", TalkBack only); removed `costs_category_recent`, `_every`, `costs_plan_stacked`, `_side`,
    `costs_share_more`, `_less`, `costs_name_placeholder`. No new dependency. Cost model, store format, split rules
    unchanged.
  - Checked: Android unit tests 694 (3 skipped, 0 failed) (new `CostCardCompactTest` 8: picture per catalogue category, % written once,
    no paper/floor ink, compact labels, plan ink contrast over all 256 frosted greys, frozen-glass refresh rule, frost
    buffer reuse, date chip); `previewApks` 1395; `lintDebug` only the pre-existing `DescribingPanel.kt` error (one of mine of the same kind fixed). On emulator-5570: card empty and with two rooms at
    font 1.0 and 1.3 (animations 0), category list with pictures, home, menu. Screens `k19/after-*.png`.
  - NOT checked: a real phone (speed, emoji font, contrast in daylight), TalkBack itself, the date picker, editing a cost
    (bin + "Usuń"), a custom category, "Więcej" opened on the device, landscape, the morph's in-between frames, API 31+ /
    33+ paths. Device state restored (font 1.3, animations 1, prefs and the costs file from backup); no test cost saved.

- **Stage K1.8 (2026-12-09, branch `k18-liquid-glass` from main e64f1c1d, not merged, not pushed; APK 1394 built): liquid
  glass on every pane, the category as one field, the card fits unscrolled, architectural room plans (impeccable: audit →
  polish, Operate mode).** OWNER on 1393: "liquid glass like Apple's" (lens at the edges, glossy rim, clear-frosted middle,
  on all buttons, animations kept); category from a list, not chips; the card without scrolling; plans like a real plan.
  - Audit before (1393, device + code): P1 the card at font 1.0 without the keyboard showed only amount → "Na co"; plans,
    split and "Więcej" below the fold (78 % height cap, 2-line category, a name-suggestion row always shown); P1 the K1.7
    contrast test ignored the grain (7 %) and the inner light (8 %): muted words under the card's title band measured
    3.7:1 over the palest frosted pixel; P2 only the cost chrome was frosted, the pills and dock stayed matte slabs; P2 the
    amount error not announced; P2 after Back hid the keyboard, a tap elsewhere (a category) brought it back (seen on the
    device, as in K1.7); P2 plans: grey partitions, pale paper, no door swings, windows a blue line. OK: targets ≥ 48 dp,
    TalkBack order, IME Next/Done. Screens `k18/before-*.png` (+ `before-plans-k17-1393.png`, K1.7's 1393 capture).
  - Glass (`ui/LiquidGlass.kt`, `LensMath.kt`, `GlassRecipe.kt`; one recipe in `matteGlass`, used by `GlassSurface`,
    `MorphSurface` and the card): one shared frosted copy (`HouseBackdrop`, now 1/4 size, blur radius 3) drawn in each pane
    through a rounded-slab lens — x → x + A·(1 − x/B)², B = 14 dp within the corner, A = 0.42 B (never folds; exact inverse).
    API 33+: AGSL `RuntimeShader` per pane with a ±12 % red/blue split at the rim; API 26–32 (and a refused shader): a
    `drawBitmapMesh` of the crop with vertices placed by the inverse lens, plus a faint cool-to-warm fringe line. Adaptive
    tint (`GlassRecipe`): the least alpha in 20–58 % keeping ink 7:1 and both muted inks 4.5:1 over the brightest frosted
    channel under that pane (`BrightnessGrid`), thinning to 35 % across the rim band; no grain, sheen or inner light on
    liquid panes; light only on the rim (top-left highlight, bottom-right glint, bevel glow). Live: copies only when the
    house drew a new frame, ≥ 80 ms apart with a large pane up, ≥ 160 ms otherwise, and ≥ 6 × the last copy+frost time.
    Panes: house pill, counter, header capsule, selection/status/hint pills, both dock tiles and their panels, "+" and its
    menu, the cost card. Opaque: the card over the list, the undo notice.
  - Card: amount 40 sp with "Kwota brutto" on its line; name | date on one line ≤ font 1.15; suggestions only while typing;
    category = one field + "Drobne" on the same line, tapping opens an inline list ("Ostatnio używane" ×3, every category,
    "Własna kategoria"; 48 dp radio rows in a 264 dp scrolling well; a choice closes it); "Na co" caption over the segmented
    control + layout button; storey names on the plans' paper; sections 12 dp; half-width plans ≤ 176 dp; height up to all
    but 48 dp of the house; a hidden keyboard clears focus; the amount error is a live region.
  - Plans (`costs/PlanSymbols.kt`, `ui/CostPlanView.kt`): white paper, light grey floors, walls solid black at their real
    thickness (showcase exterior 0.33–0.47 m, partitions 0.07–0.13 m), door swings (quarter arc + leaf) on every door gap
    from the scene's own door frames, > 2.4 m or leafless doors as two thin lines, windows as thin lines on both wall faces
    with the glazing between, names in condensed capitals (areas keep "m²", held to their figure). Swing/hinge = DISPLAY
    ASSUMPTION (the scene's doors all state "Left / In"): into a room not a hall/corridor, into the house, else into the
    larger room; hinge on the jamb with a nearer wall on the swing side; ties canonical.
  - Strings: added `costs_category_none`, `_open`, `_close`, `_recent`, `_every`; removed `costs_category_all`,
    `costs_category_fewer`. No new dependency. Cost model, store format and split semantics unchanged.
  - Checked: Android unit tests 686 (3 skipped, 0 failed) (new `LensMathTest` 8, `GlassRecipeTest` 4, `PlanSymbolsTest` 9; `CostCardGlassTest`
    card-height case rewritten to the 48 dp band); `lintDebug` only the pre-existing `DescribingPanel.kt` error;
    `previewApks` 1394. On emulator-5570 (bp29 = API 29, TCG, swangle; mesh path): pills, dock and "+" with the rim light,
    thinning tint and fringe on REALISTIC and CLAY; the lens bending the lawn into the "+" tile's rim; the frosted menu;
    the card with the keyboard; the card at font 1.0 with two rooms on two storeys, split and "Więcej" all unscrolled
    (769 dp of 914 dp); category list open and a choice closing it; plans with arcs and both selections; font 1.3 (scrolls,
    name/date stacked); animations 0 (menu and card cut). Measured on the emulator: copy 13–2 291 ms, frost 2.5–7.8 s at
    180 × 400, so the glass refreshed every 18–60 s; the UI stayed janky (gfxinfo p50 250 ms) as with 1393. Screens `k18/`.
  - NOT checked: the AGSL path (no API 33+ run; bp34 not started), a real phone (cost, look), TalkBack itself, the focus
    fix and the font-1.3 plan-label fixes on the device (made after the last device round), the morph's in-between frames,
    the date picker, landscape. Prefs, font 1.3 and animations 1 restored; no test cost saved.

- **Stage K1.7 (2026-12-09, branch `k17-cost-craft` from main 627bcea4, not merged, not pushed; APK 1393 built): the
  add-cost card crafted (impeccable: audit → craft, Operate mode).** OWNER: "the liquid glass still doesn't work and doesn't
  look good; the amount field, the place/target pickers and the rest of the card look like AI slop."
  - Audit (before, on 1392): P0 the glass read as a flat grey slab — the frost let a quarter of the house through a 72 %
    graphite tint over a copy held under 150/255, and the copy was frozen while the house kept moving behind it; P1 the
    amount, the one figure of the card, was a stock outlined M3 field with a small number; P1 22 category pills stood one
    per row at font scale 1.3 (the card a column of buttons); P1 "Cały dom"/"Na zewnątrz" were loose pills unrelated to
    the plans below; P2 every field a stock outlined box, a Material switch on its own row, "Po równo" in mint (an action
    in the chosen colour), a disabled "Zapisz" as a dark hole in the glass, the 17 stages under "Więcej" wrapped into a
    column; P2 the K1.6 notice covered the "+" (a late "Cofnij" opened the menu). Screens `k17/before-*.png`.
  - Glass: the frost recut (`ui/Frost.kt`: blur σ ≈ 2.4 copy px (radius 2, was 3), colour lifted ×1.4, each pixel's
    glare folded by a soft knee 60 → 104/255 keeping its hue) under 6 % milk and a 42 % tint (`GlassFrost`, was 72 %), a
    whole light rim and an inner light from the top edge (`matteGlass(specular)`). Live: `HouseBackdrop` takes a new 1/8
    copy whenever the renderer has drawn a new frame, at most every 80 ms, never two at once; a still house costs one copy.
    The copy is read only in the draw phase (derived "has a copy" in composition), so a refresh redraws the glass without
    recomposing the card or the workspace. The "+" menu uses the same recipe (`MorphSurface(frosted = MorphFrost)`), so
    the hand-over to the card has the same tint. Over the list or without a copy: the opaque glass, as before. Contrast
    (CostCardGlassTest): over the palest pixel the recipe can give, ink ≥ 7:1, `InkMutedOnGlass` ≥ 4.5:1.
  - Cost (measured on emulator-5570, bp29, TCG software CPU and GPU, 720×1600): copy 0.1–3 s, blur of 90×200 px 0.3–2.2 s
    — the emulator emulates every instruction; on it the as-built looks' smoke kept the house drawing, so the glass
    refreshed every ~4 s and the app's main thread was saturated (UI updates fell to minutes). Not measured on a phone; by
    arithmetic the blur is ~0.5 M float operations (< 2 ms on a mid-range ARM core) and the copy a GPU downscale of one
    surface. Battery trade-off: the copies happen only while the house itself draws (smoke, "Żywy dom"), ≤ 12 a second; the
    smoke is not paused while the card is open (the brief's alternative), because the glass now shows it.
  - Controls: amount = Barlow Condensed 44 sp tabular (`Measure.amount`, steps to 36/30 sp when long) grouped while typed
    with a narrow no-break space (drawn only, `AmountGrouping`; the field keeps raw figures; `amountInput` lets in figures
    and one comma, ≤ 2 places, ≤ 12 figures), "zł" quieter right after the figure, on a dimension line (end ticks; ink and
    2 dp while typed; error colour + caution mark + "Kwota większa od zera" — the only invalid amount left is zero),
    "Kwota brutto" under it. Name/date/quantity/note = caption over words over a line (`GlassField`, `DateField`); no
    outlined boxes; date "dziś, 9 grudnia" (year only when not this year). Category = one sideways row led by
    "Wszystkie (22)" (opens all categories wrapped in place; a choice there closes it and stands first), the chosen one
    leading when editing; a choice in the row never reorders it. "Drobne / akcesoria" = a check-box pill at the end of the
    category head (was a switch row). "Na co" = one segmented control "Cały dom | Na zewnątrz" (wash + check + semibold)
    over the two plans side by side, which dim to 50 % while a segment holds the choice and stay tappable; rooms/outline
    as before. Split bar 14 dp with ink grips, tabular per cents, "Po równo" an ink action (shown as words when already
    equal). Actions: hairline above, "Usuń" with a bin, "Anuluj" text, "Zapisz" ink button ≥ 112 dp, an outline while it
    cannot save. "Więcej": every choice list is one sideways row. Money in the counter pill and the list in tabular
    figures. The notice now ends before the "+" column (seen beside it on the device).
  - Strings: changed `costs_amount_invalid` ("Kwota większa od zera"), `costs_category_all` ("Wszystkie (%1$d)");
    removed `costs_unit` (unused); none added. `CostIcons.trash` added. DESIGN.md: the frosted exception and the card.
  - Checked: Android unit tests 665 (3 skipped, 0 failed; new `CostAmountInputTest` 4, `CostCardGlassTest` recut 8);
    `lintDebug` only the pre-existing `DescribingPanel.kt` error; `previewApks` 1393. On emulator-5570 (font 1.3 and 1.0,
    animations on and off, REALISTIC and CLAY): frosted menu over the house, card with the keyboard, "12 450,5 zł"
    grouped with the unit after it, categories row and "Wszystkie" open, segmented target, two rooms on two storeys
    (50/50 split bar), save → notice beside the "+", list, edit over the list (opaque, "Usuń" with the bin), delete.
    Screens `k17/after-*.png`. Font 1.3, animations 1 and the app prefs restored; test costs removed (back to 2 600 zł).
  - NOT checked: a real phone (glass cost, look of the live refresh), the morph's in-between frames, TalkBack, the date
    picker, the custom-category field, landscape. Seen once on the emulator and not reproduced: after a category tap the
    keyboard came back on a text field (possibly the emulator's input lag). For speed part of the device run had "Żywy
    dom" off and the CLAY look (prefs restored).

- **Stage K1.6 (2026-12-08, branch `k16-cost-look` from main c25e54d1, not merged, not pushed; APK 1392 built): the
  cost flow made to look right.** OWNER: "it looks bad" — two storeys side by side, the "+" morphs into the card, a
  milky glass card with the house visible, far less text.
  - Card: `CostCardHost` (`ui/CostEntryCard.kt`). The "+" menu's glass is handed over to the card in the same frame
    (`CostCardLink`: the `MorphSurface` reports where its glass stands, `onGlass`) and grows on into it along the dock's
    morph spring — rectangle, corner, tint, depth; words only from 85 % of the way; on close it shrinks back into the
    "+" tile. Opened from the list it rises from the bottom over the opaque glass. Animations off: a cut. Bottom-anchored,
    as tall as its content up to 78 % of the height; title and actions outside the scroll; the scroll's last rows fade
    into the glass (`fadeContentBelowFold`). A light shade (28 %) takes every gesture; a tap on it or Back closes.
  - Frost: the model is Filament's own surface, which the window cannot blur live. While the menu/card is open the
    house is paused, so one copy of the surface (`FilamentCanvas.snapshot`: PixelCopy on SurfaceView, API 24, or
    TextureView's bitmap), 8× smaller, blurred once off the main thread (`ui/Frost.kt`, three box passes, held under
    150/255), is drawn inside the card's glass, aligned to the surface, under `Palette.GlassFrost` (72 % graphite).
    Same path on API 26 and 34; no RenderEffect, no new dependency. No copy, or over the list → the opaque glass.
    Muted ink keeps ≥ 4.5:1 over a pure-white copy (`CostCardGlassTest`).
  - Plans: every storey's plan at once, two to a row at one scale (cells of one size, each fitted to the house's one
    frame), storey name above each, a check on the name when the whole storey is chosen; three+ wrap. Pinch-zoom per
    plan stays; a button beside "Na co" stacks them full width for small rooms. Half-width plans write a room name only
    where it fits whole. The plan is drawn into its own layer (re-rasterised only when it changes). Tabs and the
    "Zaznaczone też gdzie indziej" chips are gone (chips remain only for rooms no plan can show).
  - Words: 19 strings removed (hints under amount and name, "Wpisywane wcześniej", "Wybierz kategorię", the "drobne"
    explanation, the plan and split hints, "Cała kwota przypada…", "Cała kondygnacja: …", the stage note, "Koszty"
    title, …); "wkrótce · w subskrypcji" → a "wkrótce" badge; list head = the total; list row: category and a non-room
    target on one line, no chevron; empty list "Brak kosztów.". 2 strings added (the plans' layout button).
  - Checked: Android unit tests 659 (3 skipped, 0 failed; 6 new in `CostCardGlassTest`); `lintDebug` only the
    pre-existing `DescribingPanel.kt` error; `previewApks` 1392. On emulator-5570 (bp29, TCG, `-gpu guest`, font scale
    1.3 as found): menu at 1.3, card grown from the menu (hand-over frame and landing-at-tile frame recorded), frosted
    card over the REALISTIC and the pale CLAY look, keyboard up, two rooms on two storeys in one go (50/50 split),
    whole storey by the outline (check + lit walls), stacked plans, tap outside closes without touching the house,
    save → notice, edit over the list (opaque), delete, animations off (cut). Screens: scratchpad `k16/`.
  - NOT checked: the morph's in-between frames (the emulator composes ~1 frame/s; only its first and last frames were
    caught), a real phone, TalkBack, two-finger pinch on a half-width plan, a house with three storeys, landscape.
    For speed the device run used the CLAY look with "Żywy dom" off for part of it (app prefs restored afterwards).

- **Stage K1.5 (2026-12-08, branch `k15-plan-picker` from main 72090242, not merged, not pushed; APK 1391 built): rooms
  of a cost picked on a plan of the house.** OWNER: instead of room-name buttons, a top-down plan of each storey drawn
  from the finished house; tap a room to fill it with its split colour; tap the exterior walls for the whole storey;
  "Cały dom" / "Na zewnątrz" beside it; under the split bar only percentages.
  - Where: Kotlin at load time (`costs/FloorPlan.kt`, `costs/RoomRegions.kt`), from the open scene's own triangles —
    every scene the app opens (shipped, downloaded, analysed on the phone) gets a plan, and no scene byte, hash or the
    bundle schema changed (`mobile:export-scenes` rewrote identical bytes). A region = a room object's `ROOM_FLOOR` top
    face; walls = their triangles cut 0.3 m above the storey floor (doors are gaps, windows over a parapet are not),
    open section ends joined across the wall's thickness (≤ 0.7 m); windows drawn as the glazing's line.
  - Names (per storey, ambiguity named, never resolved): the model's usage word narrows to table rows of that name;
    then areas (one row within perimeter × 5 cm, or 2–4 rows summing to it = open plan), propagated only when sure; a
    storey whose name-confirmed rows are mostly off by more than that tolerance does no area matching. Marcówki ground:
    all 7 regions named, all 9 rows used once (open plan = Hol / Kuchnia / Salon + Jadalnia; 1.75 m² = Spiżarnia sits
    exactly on its tolerance, 0.31 m²); attic: 4 named by usage (Korytarz, Łazienka, Pralnia, Pokój #6), 18.3 m² and
    13.1 m² unnamed (the page's attic areas are 16–20 % under the model's floors). Other five shipped houses: no table →
    regions called by usage or area; Rukola, Werbena, Jabłonki have no room regions → outline only, storey pickable.
  - Costs: `RoomShare(RoomRef(regionId, tableKeys), bp)`; store schema 2 (reads schema 1's `roomKey` as a table key;
    the first save over a schema-1 file keeps it beside as `<file>.schema-1.json`; a newer schema is still never
    overwritten). K1 shares resolve to a region only where unambiguous (`GROUND#4` → the open-plan region), otherwise stay
    under the table's name; nothing is rewritten until the owner saves that cost.
  - UI: `ui/CostPlanView.kt` (paper, light floors, dark exterior / grey interior walls, % badge on each chosen room,
    chosen outline, storey walls lit, pinch-zoom/pan, TalkBack actions per room and for the storey, `stateDescription`);
    entry card: chips + storey tabs (with counts) + plan + "Zaznaczone też gdzie indziej" chips + split bar with % only
    (TalkBack hears name, %, zł); list rows: a small plan per storey touched, the text line kept.
  - Fixed on the way: unpicking the last room threw (K1, `Shares.reset([])`); the undo notice is 8 s (was 5 s) or the
    system's recommended time, and fully opaque. The K1 "Cofnij never seen": not a logic bug — on this emulator one
    `adb input` takes ~6 s, so the 5 s notice had gone when the tap arrived and the tap opened the row beneath.
  - Checked: Android unit tests 653 (3 skipped, 0 failed; 20 new: plan on the 6 shipped houses, matcher rules on
    synthetic regions, schema 1 → 2, draft taps), `tsc` clean, mobile-scene vitest 216, `lintDebug` only the
    pre-existing `DescribingPanel.kt` error; `tests/architecture/android.test.ts` has 4 failures that name files and
    assets this stage did not touch (OrbitCamera.kt, shipped scene count, materials, palette). On emulator-5570 (bp29,
    TCG, font scale 1.3, animations 0): plan on both storeys, 1 and 3 rooms, a border drag (53 / 13,67 / 33,33 %),
    whole storey by the outline, save, list thumbnails, a K1 cost (GROUND#4/#3/#7) shown as region 64 % + Pokój 36 %,
    delete → "Cofnij" → restored, the schema-1 file kept byte-identical beside the schema-2 one.
  - NOT checked: a real phone, TalkBack itself, pinch-zoom by two fingers (adb cannot), font scale 1.3 after the
    word-wrap fix (seen at 1.0), the other houses' plans on the device (drawn off-device only), the date picker.

- **Stage K1 (2026-12-08, branch `k1-costs`, not merged; APK 1390 built): recording real construction costs on the
  phone.** OWNER: a quick way to record what the house actually cost, so it adds up to statistics later.
  - Pure model `apps/android/.../costs/` (no Android/Compose): `Money` exact in groszy (ported from the prototype:
    overflow and currency mismatch refused), `Cost` (one gross amount; category, "drobne" flag, target, `CostType`, stage,
    exact `Quantity` in thousandths with an explicit unit, note classify it), `CostTarget` (whole house / storey / rooms
    with basis-point shares summing to 10 000 / outside), `Shares` (largest remainder in groszy, ties by pick order;
    divider moves), the 22-category catalog with stable keys and suggested stages, custom categories, `CostBook` (total =
    sum of amounts, never of splits), `CostStore` (JSON per HouseId under `files/costs`, atomic, versioned, tolerant).
  - UI: "Wydano … zł" glass counter under the house pill (counts up; a cut with animations off) → the cost list; a "+"
    tile above the dock that grows (the dock's `MorphSurface`) into "Dodaj koszt" / "Zeskanuj paragon" (disabled, "wkrótce
    · w subskrypcji"); the modal entry card with the room colour bar and draggable borders; notice with "Cofnij"; the
    house menu's Koszty row opens the list. Hidden in guest mode and on developer-gallery scenes.
  - Rooms from the project page's table, not the 3D model: the scene export writes `roomTable` into the shipped
    Marcówki index entry (18 rows, keys `GROUND#4` …; `roomTableOf` in packages/mobile-scene/src). No scene bytes or hashes
    changed. The other shipped houses have no source table in the repo → whole house / storey / outside only.
  - Checks: Android unit tests 633 (22 new), mobile-scene/reference vitest 320, `tsc` clean; `lintDebug` only the
    pre-existing `DescribingPanel.kt` error. Seen on the bp29 emulator (TCG, very slow, display lagging): counter, + menu,
    list, edit card with a 3-room split, a border drag (50/14/36 % = 1 300 + 364 + 936 zł) saved, a delete, list at font
    scale 1.3. NOT seen: the "Cofnij" notice (the lagging display never showed it within its 5 s), the date picker, a new
    entry with the keyboard, ANIMATOR_DURATION_SCALE=0, a real phone.

- **Stage L1 (2026-12-08, merged into `main`, on the phone in APK 1389): the local analyzer describes the house itself — no
  API, 0 USD.** Report `stage-reports/artifacts/v3650/STAGE_L1.md`, ADR `docs/ADR-L1-LOCAL-DESCRIBER.md`.
  - Baseline (phone path on 9 ARCHON houses): LOCAL fails on Lucerna and Rukola (plan outline), builds Werbena/Jabłonki
    with wrong storeys/eaves, misses dormers (0 of 1–3), chimneys (0–1 of 2–4) and openings the API's sketches added.
  - `describe/local-describer.ts` 1.0.0: the structure record in the structure read's shape + SET_MODULE (window panes,
    garage sections) through the correction executor (origin LOCAL); dormer readings named only (TRACE_UNCERTAIN).
    Executor 1.18.0 (BALCONY_DOOR with > 1 pane on a door → window unit). `runAnalysis({ localDescribe: 'ON' })`, set by
    `apps/local-analyzer`; off everywhere else (byte-identical).
  - Measured: panes/sections 5 of 5 comparable statements agree with the recorded API answers (4 houses); structure
    record 30 of 44 properties agree; modules only change (Marcówki, Bakopy, Werbena); no geometry change; no shipped scene
    or sealed model changed. At merge the Larchfield analyzer-contract capture (Android test resource) was refreshed: it
    predated v3.64.2, and the only scene difference was the four undivided windows becoming two-sash (display assumption).

- **Stage H8 (2026-12-04, branch `h8-plan-read`, not wired, not shipped): the numeric plan read, modular walls, roofs
  part by part, the API trust policy.** Report `stage-reports/artifacts/v3640/STAGE_H8.md`, ADR
  `docs/ADR-H8-NUMERIC-PLAN-READ-AND-MODULAR-WALLS.md`, contract §3.2.
  - `plan-read.ts` (`plan-read/2`): per storey plan, metres in the plan's printed frame — walls by centre line and
    thickness, partitions with their rooms, openings in their walls, stairs, rooms, every roof (footprint, kind, heights,
    JOINED/ABUTS/SEPARATE) — each number with its status; refusals by name. Trust policy (OWNER): taken as stated, closed
    within 5 % (misclosure distributed), snapped, held against the picture's proportions; witnesses are signals.
  - `plan-reconcile.ts`: laid on the body by the analyzer's own sheet registration; AGREED/UNWITNESSED/DISPUTED signals.
    Wall operations ADD_WALL / UPDATE_WALL / REMOVE_WALL / ADD_DOOR (registry/executor 1.17.0, origin PLAN); massing
    1.14.0 splits a one-rectangle outline on a read's lower end roof.
  - Live 3.095 USD (7 requests). Marcówki byte-identical (9/11 showcase partitions within 12 cm); Bakopy +1 pantry wall
    and door; rukoli's body lacks the garage the read states (not placed). Sealed scenes: 0 bytes changed.
- **v3.64.0 (2026-12-04): guest mode, the brand mark as vector layers, the loading mark v2 — APK 1386.**
  OWNER: a nice app with Marcówki only, analysis and house switching hidden, to send to someone; a professional logo
  animation; API analysis paused. Guest mode (`PreviewViewModel.guestMode`, on by default): the showcase house alone, no
  house menu, source sheet, analysis or status pills; a long press on the house pill switches it. The OWNER's logo is
  rebuilt as named vector layers from one design source (`apps/android/design/brand/design.py` → SVG + generated
  `ui/brand/BrandMarkArt.kt`, drawn by `BrandMark.kt`; tree line traced from the OWNER's picture, numbers only). Loading
  mark (`HouseLoaderMotion`, `HouseLoader`): no tile; the roof lifts clear into a ring as long as the roof, the house
  steps back so the ring never touches it, the ring stops at the top, folds and settles; the logo leaves on the ground
  and the model is revealed through an opening circle (no cross-fade); the house's entrance waits for the reveal. No
  system splash icon (values-v31). Launcher icon unchanged (the OWNER's bitmap). Roof-audit agent paused, not merged.
  `lintDebug` still fails on a pre-existing `ProduceStateDoesNotAssignValue` in `DescribingPanel.kt` (not touched).
- **v3.63.0 (2026-12-03): stage H7's four difficult-roof houses ship; a new launcher icon — APK 1383.**
  Report `stage-reports/artifacts/v3620/STAGE_H7.md`. Shipped beside Marcówki and Bakopy (`lucernie-v3630`,
  `rukoli-v3630`, `werbenach-v3630`, `jablonkach-v3630`, owner-v3630): three are recorded API answers replayed through the
  final rules, one a live run; none edited by hand. Bakopy stays `bakopy-g2e-v3620`: the final-code live run (stage H7
  folder `bakopy/final1`) was worse — the API outline body replaced the analyzer's (cause handed to H7: body arbitration
  1.7.0). Launcher icon: an axonometric house with a gable frame on its dashed plan outline, adaptive + monochrome.
- **Stage H7 (2026-12-03, branch `h7-roofs`, not yet wired): difficult roofs through the API, two iterations, four houses.**
  Report `stage-reports/artifacts/v3620/STAGE_H7.md`, ADR `docs/ADR-H7-DIFFICULT-ROOFS-THROUGH-THE-API.md`.
  - Houses: lucernie ver. 3 (gable + wall dormer), rukoli 4 (hip, lower garage, two wall dormers), werbenach 4 (hip,
    three wall dormers, lower garage), jabłonkach 24 G (gable + wide wall dormer).
  - Rules: ADD_DORMER on any model as one insert of the one roof (registry/executor 1.16.0), roof rows as the height
    datum, a narrow cross gable is a wall dormer (reviewer and structure read; LOCAL and massing), describe prompt 1.6.0
    (the roof part by part), index 1.3.0 (roof form), dormer planes under the roof's id with the module, hip cappings,
    closure (hip side plane / dormer walls), arbitration 1.7.0 (plan-confirmed LOCAL keeps its detail), viewer: a
    dormer goes with the roof.
  - Live: 6 runs, 6.27 USD (H7 ledger). Sealed scenes: 0 bytes changed. Not done: a lower roof at another level the
    outline does not split, restating a present dormer (glazing), a live run on the final commit.

- **Stage H6 (2026-12-03, branch `h6-api`, not yet wired): what the showcase needed, asked of the API and built by rules.**
  Report `stage-reports/artifacts/v3610/STAGE_H6.md`, ADR `docs/ADR-H6-FEATURE-CLASSES-THROUGH-THE-API.md`.
  - Exterior comparison of Bakopy (source renderings and elevations against the model from the same viewpoints): 23
    differences — QUESTION 2, READER 2, ANALYZER 14, NO_OPERATION 8.
  - Rules: ADD_GABLE_FRAME, ADD_SLAT_SCREEN, `leafMaterial`, the palette measured on every elevation read (roof,
    chimney, timber), end clip and junction shift on updates, a smaller finish kept inside a later zone, no reading bound
    to a party doorway, a pergola's host line. Registry/executor 1.15.0 (after the roof merge), describe prompt 1.5.0,
    which also states the roof form (SET_ROOF_JOIN).
  - Live: 5 runs, 7.645 USD (ledger 20.655588). Delivered run 3 (scratchpad `stageH6/bakopy/deliverable/`): both gable
    frames, the slat screen, the dark entrance leaf, the measured palette, the composite roof's module and the stated
    join. It lacks the wing gable glazing and the garden pergola, both fixed after that run (run 4 builds the glazing).
  - Not done: a delivered run on the final code, a live Marcówki run (a 0 USD replay scores 22/34: +1 colours, −3
    recorded answers stale), the far-jamb delivery rule, a terrace the model lacks, eave band, plinth.
- **v3.62.0 (2026-12-03): stage R — the composite roof; the "Kinowy" HDR look — APK 1382.**
  Reports `stage-reports/artifacts/v3610/STAGE_R.md`, ADRs `docs/ADR-V3620-THE-COMPOSITE-ROOF-ONE-ROOF-OF-PLANES.md`,
  `docs/ADR-HDR-CINEMATIC-LOOK.md`.
  - A wing whose ridge and eaves agree with the main roof's (within 5 cm / 25 cm) runs into the main slope along two
    valleys (the analyzer's `attachedGableLayout`); the delivery rule `joinRoofSystems` makes a gable and a wing's planes
    ONE roof of planes (a ROOF assembly under the gable's id). `compilePlaneRoofAssembly` lays the module on any plane
    (jack rafters at valleys, battens per course, verge flashings, ridge cappings, a valley sheet). Android: roofPlane and
    roofEdge are roof kinds, so "Bez dachu" takes the whole roof. Reader: SET_ROOF_JOIN (registry/executor 1.14.0).
  - Scenes changed: seven v35421 scenes with a ROOF assembly (one roof object now), Bakopy (`bakopy-g2e-v3620`: H5's
    delivered model through the new rules, no hand edits). The showcase is unchanged.
  - „Kinowy" look: AgX tone mapping, a grade, bloom, vignette, SSAO, soft sun shadows, a procedural sky (SH light,
    reflection cubemap, gradient background); a lighter quality setting. Rendered off-device with desktop Filament only.
- **v3.61.0 (2026-12-03): stage H5 — what the reader says reaches the model; Bakopy re-delivered — APK 1381.**
  Report `stage-reports/artifacts/v3600/STAGE_H5.md`, ADR `docs/ADR-H5-WHAT-THE-READER-SAYS-REACHES-THE-MODEL.md`.
  - An information trace per run (`research/source-to-model/trace/information-trace.ts`): every statement of the
    remote reader with its fate in the analyzer. On Bakopy the half-wall glazing WAS named three times and refused by
    the analyzer; the pergola was named twice and had no operation; the post was named by nobody.
  - Five general rules, each tested: a smaller copy of a picture is not sent again; an opening mostly (≥ 60 %) inside a
    new opening is absorbed; ADD_PERGOLA (registry and executor 1.13.0); the plan keeps an opening's place against an
    elevation sketch (≤ 0.4 m); a glazed opening under a raked head gets a window fill. No change asked in prose.
  - Depth per role: description at the higher effort reads more (14 → 18 statements); by itself it built nothing
    better. Larger source pictures do not exist on the page.
  - The independent test (stage B, `STAGE_B_MARCOWKI_FROM_SCRATCH.md`): Marcówki from scratch 21/34 OWNER look points
    (H5 settings 24/34) against the showcase's 34/34.
  - The shipped Bakopy scene is H5's final delivered run, unedited (`bakopy-g2e-v3610`, owner-v3610). Still missing: the
    wing roof's module, two glazed doors ("no host wall"), the slat screen, run-to-run variance (6–8 of 13 openings).
- **v3.60.2 (2026-12-03): stage H4 — the reader DESCRIBES, the analyzer PLACES; a second house through the link — APK 1380.**
  Report `stage-reports/artifacts/v3600/STAGE_H4.md`, ADR `docs/ADR-V3600-THE-READER-DESCRIBES-THE-ANALYZER-PLACES.md`.
  - Why no run ever proposed a module (read from the recorded H3 exchanges): the question was never asked (the check
    prompt forbids describing the house) and no perspective reached the reviewer. Now: a DESCRIPTION step
    (`wiring.describe`, off by default; the research runner's `--describe`) — one request, every element of the index
    accounted for by id, only SET_MODULE / SET_ROOF_MODULE / SET_TERRACE / SET_LINING taken from it; perspectives
    reach every look.
  - One facade reading is one observation (gable finishes are delivered: Marcówki 3 → 14–15 finishes committed); an
    elevation is tried at the side's silhouette when its walled length fails (the 14 % "scale error" was the gable
    frames' ends); the module decides the unit's family (a sliding unit on a door-filled opening is placed, not
    refused); a pixel's colour is measured for the smallest zone it lies in.
  - **Measured live (four runs, 2.69 USD; ledger 5.68 USD):** Marcówki — LOCAL stands uncontradicted, 16–17 of 36–37
    sketch proposals kept, 7 of 22 elements described and kept, quality RECOGNIZABLE_PARTIAL with 2 open, 0 KEY.
    **Dom w bakopach (G2E)** — a house the analyzer had never seen, from its public page: 3 masses, 14 rooms, 28
    openings, 2 chimneys, 15 finish regions, 3 of 20 elements described and kept, RECOGNIZABLE_PARTIAL with 1 open.
    It ships in the app as the second house, exactly as run 2 delivered it (`bakopy-g2e-v3600`, sealed model
    `packages/candidates/src/owner-v3600/`), named "Z linku przez analizator i API — bez ręcznych poprawek".
  - **Not done, measured:** the description finds about a third of a house's elements in the pictures (one
    description per side with that side's elevation enlarged is the next step); no operation for a balcony, a gable
    frame, a pergola, a roof module on a roof stated in planes (the Bakopy wing's roof is bare), an opening on a wing
    gable the model lacks; nothing reviews a stated module against the source; `SET_FINISH.alignTo` has no reader
    that states it; `wiring.describe` is used by the research runner only — no host turns it on.
  - v3.60.1: "Animacja budowania" begins once the menu has closed (APK 1379).
- **v3.60.0 (2026-12-02): the OWNER's points on APK 1377 — the roof module in the model, the openings against the plans, a finished deck, stage H3 — APK 1378.**
  ADR `docs/ADR-V3600-ROOF-MODULE-OPENINGS-AGAINST-THE-PLANS-FINISHED-DECK.md`.
  - **The roof is a module of the model**: `Roof.assembly` (`RAFTER_TILED`, catalogue `ROOF_ASSEMBLY_CATALOGUE`), the
    delivered rule `assignRoofAssemblies`, the compiler `compileRoofAssembly` — rafters, trimmers at every roof opening,
    battens, verge flashings CUT PLUMB at the eave and the ridge, a ridge capping; parts `ROOF_RAFTER`, `ROOF_BATTEN`,
    `ROOF_FLASHING`. The Android viewer reads them (`SceneObject.moduleParts`, `RoofModule`); it lays only the tiles.
    Gable roofs on a rectangle; `roofPlanes` roofs, more catalogue entries and dormers as inserts are next.
  - **Openings against the plans**: ground floor within 3 cm (unchanged). The gable glazings are the analyzer's own
    again (270/320, 234/303 between pieces of wall) — the v3.55.5 trace to the frame legs is withdrawn. A balcony
    door's transom meets a raked head (`fills.ts`): its outer top corner is on the head. Rooflights are the printed
    78/118 about the plan's symbols.
  - **A finished deck**: `Terrace.cover.border` — a border board along every edge, rows whole inside it, 34 cm boards
    with a 3.5 cm joint, the platform in the base's material; pieces toned as themselves; boards arrive as the tiles do.
  - `SET_ROOF_MODULE` (registry / executor 1.12.0): a reader states a pitched roof's module and its finished edges.
  - The house's menu has "Animacja budowania": the entrance once more, on request (`replayEntrance`).
  - **Stage H3** (`stage-reports/artifacts/v3590/STAGE_H3.md`, ADR
    `docs/ADR-V3590-BODY-ARBITRATION-CHARGES-A-REPLACEMENT-FOR-WHAT-IT-LOSES.md`): body arbitration 1.6.0 charges a
    replacement for what no operation lays again (storeys, rooms, stairs, balconies): it then takes a statement about
    the plan or two independent statements; otherwise LOCAL stands and the statements stay as open contradictions. On
    a 0-USD replay of the H2 exchanges the decision turns from REPLACED_BY_SOURCE_BODY (1 storey, 0 rooms) to
    LOCAL_STANDS (2 storeys, 13 rooms, 2 balconies). Two new live runs (1.42 USD; ledger 2.99 USD) kept LOCAL by the
    older rule — the new refusal was NOT exercised live. The reader's kept corrections did not move the house toward
    the showcase (exterior openings matching it: 9 of 12 untouched, 8 and 6 after corrections); no run proposed
    SET_MODULE, SET_LINING, SET_TERRACE or `alignTo`. Named next: one facade reading as one observation for gable
    finishes, a registration that takes its scale from two heights, operations for a balcony / a storey on an
    outline-built body. APK 1378 was built before this merge; nothing of H3 runs on the phone.
  - **Not done:** the analyzer reading rooflight callouts from the attic plan; roofs stated as planes; a general
    coplanar-merge detector (v3.59.0's open point); the link → showcase path (stage H3).
  - Android UI: the OWNER tests on a phone.
- **v3.59.0 (2026-12-02): the OWNER's points on APK 1376 — a roof built piece by piece, flashings, a coping, one eave board — APK 1377.**
  ADR `docs/ADR-V3590-ROOF-BUILT-PIECE-BY-PIECE-FLASHINGS-COPING-EAVE-BOARD.md`.
  - A covered roof is BUILT (`RoofBuild`): rafters, then battens, then tiles arriving AS the wave; while it is built
    its own body is not drawn, so the house is seen between the timber. No second wave (`TileWave`, `wave` removed).
  - Rafters and battens are real members (boxes of their own, each a piece), not strips on the roof's plane.
    Still presentation, not a roof module of the model.
  - Verge flashings and ridge cappings close the covering (`RoofFlashingMesh`).
  - `assignParapetCopings` + member role `COPING`: a flat roof's parapet ends in sheet metal; next to a balcony the
    coping comes down to the balcony's top, so the render of the two meets in one line.
  - One eave board along the whole roof instead of a piece over each gable frame; in clay a facade frame takes its
    wall's value.
  - **Not done:** a general detector that merges coplanar faces of one finish across elements (two symptoms fixed at
    their causes); the link → showcase path is as v3.58.0 left it.
  - Android UI: the OWNER tests on a phone.
- **v3.58.0 (2026-12-02): the OWNER's points on APK 1375 — pieces, battens, levers, finishes on their lines, stated relations — APK 1376.**
  ADR `docs/ADR-V3580-PIECES-BATTENS-LEVERS-FINISH-LINES-STATED-RELATIONS.md`.
  - `technical.mat` is compiled twice: `technical`, and `pieces` for meshes whose vertices say which piece they
    belong to. A roof's tiles and a deck's boards each move as ONE piece: the tiles' wave opens the gaps between
    them (it replaces the cloth-like lift of v3.57.1), and an element that has taken its place lays its pieces one
    after another (`PieceAssembly`).
  - Battens and counter-battens under the tiles (`RoofStructureMesh`, presentation from the tiles' own course
    layout). **Not a roof module of the model** — no rafters, nothing in the schema or the registry; named as the
    next step for the roof.
  - Tiles are cut square to a rooflight's collar and to a stack (pieces of a tile), not trimmed with slanted cuts.
  - The compiler states a handle's lever as a piece of its own (`MeshMotion.lever`); the viewer plays it before
    the leaf or sash opens. A moving sash's pane is a renderable of its own (no self-shadow: the rooflight flicker).
  - Finish skins are SEATED in their wall (`SurfaceRegion.seated`, set by a delivered rule): no hairline of the
    wall's colour at their ends, corners and reveals. Sealed scenes keep their bytes; only the showcase changed.
  - `tidyFinishRegions` follows a balcony's free end and underside and an opening's level head. A reader can STATE
    the relation (`SET_FINISH.alignTo`, registry 1.11.0 → `ALIGN` constraints), held from further away.
  - Kept corrections are delivered: the run compares the base they name with its model AFTER the delivery rules
    (the stage H defect); regression test `patch-delivery-v3580.test.ts`. Prompt 0.9.0 no longer contradicts
    SET_MODULE / SET_LINING on perspectives.
  - **Link → model on the phone is unchanged**: the phone analyses offline with no remote reader (by contract no
    client holds a key); the remote reader runs only on a host, and no host is configured in this repository.
  - **Stage H, second live run** (`stage-reports/artifacts/v3580/STAGE_H2.md`, 0.81 USD): the kept corrections are
    now delivered (23 of 42 sketch proposals; the first run delivered none). The delivered house is still far from
    the showcase: this run's body arbitration replaced the analyzer's two-storey body with a one-storey body built
    from the outline (the first run kept it on the same pictures), and the gables' recesses, glazing and balconies
    have no operation. NEXT for the link path: an arbitration that weighs what a replacement loses; operations for
    a recess, a balcony and a raked glazing on an outline-built body; then a host.
  - Android UI: the OWNER tests on a phone.
- **v3.57.1 (2026-12-02): the OWNER's first device test (APK 1374) answered — APK 1375.**
  ADR `docs/ADR-V3571-ENTRANCE-WARMUP-SET-IN-PLACE-TILE-WAVE-GLASS-DEPTH.md`.
  - The entrance waits until the app has drawn 10 frames on time (the house a speck meanwhile) and runs on the
    frame clock, not the wall clock: no stutter at the start.
  - Elements are set in place one after another round the house (brought in, set down, a rebound and a squash, a
    glow that fades); each stage has its own time.
  - A roof that has landed sends a wave through its tiles (`wave` in `technical.mat`, a vertex displacement).
  - Glass writes depth and its sun spot is softened; the sky's sheen is painted from the look's backdrop: the
    panes no longer flicker as the model turns.
  - Android UI: the OWNER tests on a phone.
- **v3.57.0 (2026-12-02): the scenery — the model on its base, trees, the little people — APK 1374.**
  ADR `docs/ADR-V3570-SCENERY-BASE-TREES-LITTLE-PEOPLE.md`.
  - `presentation/Scenery.kt` (pure): a round base of lawn, a path of slabs to the entrance, swaying trees and
    bushes, a resident walking the terrace, a dog running round the house, a cat by the door — placed from the
    scene's own facts, the same on every load, for every house.
  - `render/SceneryEntities.kt`: one renderable per item, one material instance per tone; no pick, no id.
  - Shown in the home looks that lay a ground, while the whole design is shown and "Żywy dom" is on.
  - Android UI NOT_VERIFIED.
- **v3.56.0 (2026-12-02): the house alive, standing inside a room, the owner's room names — APK 1372, 1373.**
  ADR `docs/ADR-V3560-ALIVE-HOUSE-ROOM-VISIT-OWNER-ROOM-NAMES.md`; the audit and the proposals it answers are in
  `stage-reports/artifacts/v3559/AUDYT_I_POMYSLY.md`.
  - `presentation/Liveliness.kt`: the entrance (the house built stage by stage while the camera flies in), an
    object's way into view (grow, drop, pop) and its answer to a touch, the idle sway, the wandering sun, an element
    opening by itself now and then; smoke in every home look; a start shows the look last chosen, else REALISTIC.
  - Renderer: one transform per object, the parent of its renderables.
  - `camera/RoomView.kt`: the camera stands in a room's corner at eye height with a wide lens (`OrbitPose.lensDeg`);
    ways in from the Widok panel and from a chosen room.
  - The owner names rooms on the phone (`RoomNames`); 8 of 13 rooms have no name from the source, and the plan's
    segmentation merged rooms — analyzer work, not done.
  - A paved terrace's platform takes the ground slab's material: one base colour.
  - Not done: a departing lift for layers that go, a route through a door, the further "life" packages, the cost
    workspace (needs the OWNER's decision on where amounts come from).
  - Android UI NOT_VERIFIED.
- **v3.55.9 (2026-12-02): glass order, coping line, chunky boards, the storybook look — APK 1371.**
  ADR `docs/ADR-V3559-GLASS-ORDER-COPING-BOARDS-FAIRYTALE.md`.
  - Railing glass is drawn after every pane (`GlassOrder`, priority 5).
  - The translucent material draws back faces before front faces, so the balcony glass no longer flickers.
  - `tidyFinishRegions` drops a ≤ 15 cm band along a wall's top: a coping line, not a finish. This removes the garage's white line.
  - Deck boards are a display assumption of 26 cm with a 2.2 cm joint and 4 cm thick. The rows fit the terrace whole, with no edge sliver; the phone reads the rows' phase.
  - New home look FAIRYTALE ("Baśniowy"):
    - the model's finishes repainted in storybook colours;
    - golden sun and lilac shade;
    - a painted gradient, mottling and a warm rim (`stylize` in `technical.mat`);
    - a soft outline and chunkier finishes.
  - Audit: 129 models clean.
  - Named next: one colour for the ground layer's sides.
  - Android UI NOT_VERIFIED.
- **v3.55.8 (2026-12-02): audit of differences, symmetry and lines; interior — APK 1370.**
  ADR `docs/ADR-V3558-AUDIT-RULES-STAIR-SILLS-CATALOGUE.md`.
  - New general delivery rules:
    - `closePartitionGaps` closed 12 partition ends that stopped 15 mm short of the exterior walls;
    - `unifyNearColours` makes one white of the frame and the wall;
    - `alignOpeningHeads` puts a head 3.5 cm off onto the shared head;
    - `unifyRooflights` gives one size and one row.
  - The eave band over the frames is flush.
  - Traced glazing edges snap to the frame legs.
  - The garden glazings are a mirrored pair.
  - Interior: `assignStairBalustrades` and `compileStairBalustrade` add a handrail, newels and bars on the well side.
  - Module windows get outer sills (display assumptions).
  - Left and named:
    - the two chimneys differ by 8 cm;
    - the frames differ by ≤ 2 cm.
  - The ADR proposes the next catalogue of ready elements.
  - 129 models clean; TS 385, JVM 539 green.
  - Android UI NOT_VERIFIED.
- **v3.55.7 (2026-12-02): APK 1369.**
  - The triangular glazings' raked heads run parallel to the 40° roof (OWNER). Their extent to the frame legs and the
    short edge stay traced; the tall edge is derived from the slope, against the printed 320/304/303 (the conflict is
    recorded).
  - A defect in the v3.55.3 rule is fixed: the jamb rule moved a finish edge to the far jamb of an opening the finish
    already covered, cutting the gable timber and graphite back. Covered openings are now skipped, and a jamb next to
    a frame leg goes on to the leg.
  - `tidyFinishRegions` runs to a fixed point, so it is idempotent.
  - 129 models clean.
- **v3.55.6 (2026-12-01): the OWNER's points on APK 1367 — APK 1368.**
  - The three triangular glazings are traced on the elevations at 25.5 px/m, to the frame legs:
    - front: 3.26 m wide (the printed width is 270; the conflict is recorded as SOURCE_DERIVED);
    - rear: 2.54 m and 2.50 m.
    - The modules' mullions and transoms are traced from the same elevations.
  - SET_LINING (registry 1.10.0) reaches a flat roof's edge-band underside (`fascia.soffitMaterialId`) and a wall's
    face. The garage canopy soffit and the recess return are timber.
  - The garden left timber panel is traced.
  - The dark render is the elevations' graphite #535556; it was the catalogue's #3a3a3c.
  - Eave-return bands carry the eave's face over gable frames (rule-made frames only).
  - 129 models clean; Android UI NOT_VERIFIED.
- **v3.55.5 (2026-12-01): terrace coverings as pieces, SET_TERRACE, parapet bands, a 12-view audit — APK 1367.**
  ADR `docs/ADR-V3555-TERRACE-PIECES-SET-TERRACE-PARAPET-AUDIT.md`.
  - `Terrace.cover` + rule `assignTerraceCovers`: decking and paving are compiled board by board and slab by slab
    (`TERRACE_COVER`, each a closed solid with real gaps, 1 mm off the platform).
  - Shader kinds 8/9 draw each piece's face and darken the platform under it.
  - SET_TERRACE (registry 1.9.0), and element index 1.2.0, which lists balconies, gable frames and terraces.
  - `alignParapetBands`: the garage annex's 5.6 cm parapet step is gone.
  - The rooflight frame is drawn as joinery.

  129 models: 0 invalid / 0 new compile errors / 0 new closure findings (closure run on every model). Stage H live run
  started (results recorded separately). Android UI NOT_VERIFIED.
- **v3.55.4 (2026-12-01): the OWNER's points on APK 1365 — APK 1366.** ADR
  `docs/ADR-V3554-REVEALS-STRAIGHT-FINISHES-TWO-WAY-SASH-DECKING.md`. The changes:
  - Traced finish outlines are straightened (`straightenOutlines`: weld, shared pieces simplified once, near-axis
    edges made exact), and an edge goes to a gable frame's leg.
  - Reveals are lined in the finish of the face they open through (`revealLinings`, module fills only).
  - TURN_TILT sashes open both ways (`MeshMotion.alternate`): a balcony door turns first; the app alternates.
  - Decking is drawn as laid: 7 mm gaps, arris, ribs, staggered butts, anti-aliased.
  - The rooflight collar is 5 cm wide, 2.5 cm high, in the roof's material.
  - The roof covering no longer treats rooflights as blockers, and it shortens tiles at openings and stacks.
  - First live API check of the perspective readings (`stage-reports/artifacts/v3554/API_CHECK.md`):
    - 4 confirmed;
    - the raked-glazing balcony doors not distinguishable to the model (the OWNER's reading kept).

  129 models: 0 invalid / 0 new compile errors / 0 new closure findings. Android UI NOT_VERIFIED.
- **v3.55.3 (2026-12-01): the OWNER's points on APK 1364 and stage F — APK 1365.** ADR
  `docs/ADR-V3553-DETAILED-MODULES-LININGS-PALETTE.md`. Framed raked glazing (module transoms) with balcony doors;
  a glazed entrance leaf (STRIP); real hardware (cylinders: levers on rosettes, escutcheons, pull bar + button, sash
  grips) and sash laps; a sectional door on its track (`track` motion, a group per section); chimney crowns (one
  stepped closed solid, open flue, pot) + smoke in the as-built looks; rooflight collars (spread ≤ half the gap to a
  neighbour); `Balcony.soffitMaterialId`, `WallPanel.liningMaterialId` and SET_LINING (registry 1.8.0); a band runs
  to the door standing in it; mullions inset 2 mm (no coplanar faces); patterns in REALISTIC; appearance consumer
  1.2.0 measures class colours on the source (stage F). The perspectives' facts go through `executeCorrections`
  (`packages/mobile-scene/scripts/observations-v3553.ts`, 7 COMMITTED). 129 models: 0 invalid / 0 new
  compile errors / 0 new closure findings. No live API run (no key). Android UI NOT_VERIFIED.
- **v3.55.2 (2026-12-01): OWNER's corrections to APK 1363 and stages C, B (contract), G — APK 1364.** ADR
  `docs/ADR-V3552-GROUND-TAP-SASH-FINISHES-CONTRACT.md`. One ground layer with no gaps (plinth withdrawn; a piece
  carried on under a frame leg / ground pier); a tap opens through glass (`TapRay`) and lights nothing up; a module
  rooflight is a fixed frame and a moving sash (ring, pane, handle); `WINDOW_HANDLE` on every opening sash, door
  handles on both faces; finish regions run to their wall's edges and behind a gable frame's band (stage C); SET_MODULE
  in correction registry 1.7.0 generated from the catalogue, element index 1.1.0 lists fills and rooflights; finish
  catalogue + `Material.finishClass` (classified by rule); the "Szczegółowy" look draws boards, render grain, decking,
  paving procedurally (`technical.mat` `pattern`, matc 1.75.1). 129 models: 0 invalid / 0 new compile errors / 0 new
  closure findings. No live API run (no key). Android UI NOT_VERIFIED.
- **v3.55.1 (2026-12-01): stages A + D + E of `docs/PLAN_V355_MODULES_API_FINISHES.md` — joinery modules with
  motion, the gable frame as one plate, one ground base; showcase `marcowki-c-v35501`, APK 1363.** ADR
  `docs/ADR-V3551-JOINERY-MODULES-GABLE-FRAME-GROUND-BASE.md`. One module catalogue (`model/src/modules.ts`, 8
  modules, catalogue 1.0.0) read by the schema (optional `module` on window/door/rooflight; `frameId` on a verge end;
  schema stays 1.9.0, additive — every earlier scene re-exported byte for byte), the compiler (each sash / leaf /
  sections / rooflight glazing its own mesh with a stated `motion`: rotate | translate | fold) and the bundle; Android
  plays the bundle's motion and infers nothing (heuristics removed). Three general delivery rules
  (`geometry/src/delivery-rules.ts`), applied in every analyzer run before the scene and to the showcase: modules from
  what the model states (an undivided pane with nothing stated stays fixed), returns + verge board → one GABLE_FRAME
  plate (the roof keeps only the cap), ground undersides levelled + one PLINTH under the exact union. Held on all 129
  registered models: 0 invalid, 0 new compile errors, 0 new closure findings; 18 frames unified, 25 plinths, 2005
  moving meshes. Stage B (API contract) not run: no key in this container (Anthropic hosts take no network secret;
  `BUILDPLAN_ANTHROPIC_API_KEY` as an environment variable, new session). Full vitest 4793 pass, 10 fail = the
  pre-session architecture tests; Android JVM green; lint unchanged. APK 1363 (`stage-reports/artifacts/v3551/FILES.txt`).
  Android UI NOT_VERIFIED (no device).
- **MARCOWKI-AUDIT round 2 (2026-12-01): only Marcówki in the app, doors and windows open on a tap, glass reads as
  glass — showcase `marcowki-c-v35423`, APK 1362.** Hashes `stage-reports/artifacts/marcowki-audit-r2/FILES.txt`; full vitest 4774 pass (10 pre-session architecture failures). The old model appeared because the app restored the last chosen
  house (`marcowki-c-v35414`); now every exported scene lives in `apps/android/app/scenes` and the build ships the
  showcase alone (`ShipShowcaseScenesTask`). Schema: optional `Window.operations`; owner-v35423 (`2ac7ee12…`): the
  garden and east glazings as lift-and-slide doors. Android: `presentation/OpeningMotion` + renderer moving
  renderables (swing / roll-up / slide / tilt), tap toggles; glazing 72 % dark glossy. ADR addendum in
  `docs/ADR-V35422-VERGE-CAP-AND-OWNER-AUDIT.md`. JVM 528 green; lint unchanged; architecture tests = the 10
  pre-session failures. Android UI NOT_VERIFIED (no device): the motions themselves were never seen on a screen.
- **MARCOWKI-AUDIT (2026-12-01): 1:1 audit of Marcówki against the ARCHON page and its fixes — showcase
  `marcowki-c-v35422`, APK 1361.** APK 1361 (`0.1361.0-owner`, signer `6e48fac4…`, commit `83ff46b4`), hashes `stage-reports/artifacts/marcowki-audit/FILES.txt`; full vitest 4765 pass, the 10 failing architecture tests all pre-date the session (baseline run on `e1effd53`); Android JVM 521 green; lint = the pre-existing DescribingPanel error, 38 warnings. Audit and results `stage-reports/MARCOWKI_AUDIT_1TO1.md`, ADR
  `docs/ADR-V35422-VERGE-CAP-AND-OWNER-AUDIT.md`. Schema 1.9.0 + optional `verge.cap` (covering over a gable frame;
  compiler emits it as ROOF in the roof material; reconstruction caps every frame, 0.05 m display assumption; every
  earlier scene re-exported byte for byte). Owner-v35422 (`230f8560…`, same model id as v35414, derivation
  `research/source-to-model/marcowki-audit/derive-v35422.ts`): cap, roof/timber/chimney colours measured in named
  source boxes, entrance solid leaf + sidelight, glazed garage-to-garden door, timber deck — geometry and ids v35414's
  to the byte. Realistic look wears the model's finishes. Not done: analyzer palette reader, timber boards as
  presentation, F1 rear gable windows (uncertain). Android NOT_VERIFIED.
- **MARCOWKI-REALISTIC (2026-12-01): turntable start fixed, new look "Realistyczny" — APK 1360.** Hashes in `stage-reports/artifacts/marcowki-realistic/FILES.txt`. OWNER: the
  automatic rotation does not work; improve the Marcówki visuals with an additional, more realistic look. Turntable:
  it started only when the camera was panned < 5 % of the house's radius and stood ≥ 85 % of home's distance, and a
  pinch toward the fingers (round D) pans the camera — after any pinch it waited for "Dopasuj" with the whole house
  on screen. Now `Turntable.wholeHouseInView` asks whether every object box corner is inside the content frame
  (TurntableTest reproduces the pinch case: pan past 5 %, house in view → starts; close-up, off-screen pan, parallel
  view → holds); the ⋮ menu's hold resets when the menu leaves composition. Still opt-in (⋮ → obrót), off by default.
  Look: `PresentationMode.REALISTIC` (HOME family, rail "Realny"): presentation only — white plaster, anthracite glazed
  tiles (roof cover on) and frames, timber, dark mirror-like glazing, 95 klx afternoon sun, blue sky fill, lawn ground
  sheet with the shadow, no ink; geometry, objects and model untouched (HouseLooksTest invariants + a dedicated test).
  Evidence-raster previews outside the repo. JVM 520 green + 3 skipped; lint unchanged (DescribingPanel only, 38
  warnings). Android NOT_VERIFIED (no device here): Filament shading, shadow on the lawn sheet, turntable after a pinch.
- **MARCOWKI-UI-CRITIQUE (2026-11-30): design critique of `apps/android` and fixes from it — APK 1359.** Owner test APK 1359 (arm64, `0.1359.0-owner`, signer `6e48fac4…ca0da`, scene `680a3f4b…` unchanged), hashes in `stage-reports/artifacts/marcowki-ui-critique/FILES.txt`. Critique
  snapshot `.impeccable/critique/2026-11-30T17-39-52Z__apps-android.md` (25/40; P1: engineering vocabulary on the
  import result and "czego brakuje"). Changes: the import result shows the verdict, one plain sentence and "Otwórz w 3D"
  first, the model assessment, measurement, sheets and completeness record folded under "Szczegóły analizy"; the source
  sheet the same (verdict + sentence read, record folded); the analysis run puts stage, bar, % and "Przerwij" first,
  the live sheet folded ("Zobacz, co analiza czyta"), TalkBack announces stage changes and the silence title, never the
  per-second counters; the Etapy line reads "Teraz: Ściany, 40% etapu — <current task>", the tile's spoken figure says
  "procent etapu"; the in-progress stage shows "Zakończ i zacznij" and "Pokaż stan w 3D", rarer actions behind
  "Więcej"; "mark earlier stages done" is asked in a dialog, also right after the first "Ustaw jako aktualny"; the tile
  invites "Ustaw etap budowy"; source marks are shape-coded (dotted/thin/thick/crossed, unused readings dashed) with
  colours as `Palette.Mark*` and a legend in words; localized spoken percents; status pill `onClickLabel`; ellipses on
  the badge and view chip; the now line and hidden line grow with large text. DESIGN.md + sidecar typography say Barlow.
  JVM 518 green; lint unchanged (the pre-existing DescribingPanel error only, 38 warnings); assembleDebug green.
  Android UI NOT_VERIFIED (no device here): check font scale 1.3 and animations off on `apps/android` screens, the
  import result order, the stage dialog flow. Not done: an element-word "Czego brakuje" list (the record's `missing`
  types have no owner vocabulary yet — nothing is guessed), the stage editor as its own sheet, the empty catch in
  `DownloadedScenes.touch` (documented, deliberate), unused `HouseDrawing.kt` (kept).
- **MARCOWKI-UI-D (2026-11-27): round D of variant C — audit, motion without displacement, character, idle
  turntable — APK 1357.** OWNER request after 1356 (audit and keep improving; tiles must transform without moving
  anything else, smoothly, without flicker; more character, clarity and pleasure; e.g. an opt-in slow rotation; future
  features). Report `stage-reports/MARCOWKI_UI_D.md`, owner note `stage-reports/README_MARCOWKI_UI_D.md`. Seven audit
  lenses (115 findings, 80 ideas) → adversarial verification (82 verdicts, none invented) → plan + completeness critic →
  four-dimension code review with verification. Dock is window arithmetic (`DockLayout.of`); staged LIFT→GROW morph on
  critically damped springs that never crosses the other tile (JVM sweep test); insets without the keyboard and by
  arithmetic; two-line tiles ("Widok / Cały dom", "Etapy / 40% · Ściany"); one Widok panel; low Etapy panel with
  "Odtwórz budowę", "Zakończ i zacznij", quick %; landscape panels in the dock column with the house beside it. 3D:
  contact shadow rings (`presentation/ContactShadow`), explicit ACES grading, DR off, LiSPSM off, mint selection by the
  element's own edges, ground line under elevations, pinch toward the fingers, fling glide (`camera/OrbitInertia`),
  pitch ≥ −10°, TalkBack actions on the 3D view. Opt-in turntable (`camera/Turntable`, ⋮ menu, off by default): 6°/s
  after 5 s, all-angle fit about the smallest enclosing circle, 30 Hz, 5 min cap, showroom fade; held by panels, menu,
  finger, glide, reduced motion, TalkBack, battery saver, thermal, parallel view, close-up, empty stage (the menu says
  why). Model a66428c8… / scene 680a3f4b… unchanged. JVM 518 green + 3 skipped; lint: the pre-existing DescribingPanel
  error only, 38 warnings. Emulator only (Android 10, TCG); the last review fixes are JVM-tested only (the emulator
  session hit its 2 h limit). Next: phone check, perspective↔parallel blend, playback as a dock moment, hold to compare.
- **MARCOWKI-UI-C (2026-11-27): OWNER chose variant C "Minimalny dok" — APK 1356.** Package
  `BuildPlan-UI-C-START.zip`. Report `stage-reports/MARCOWKI_UI_C.md`, owner note `stage-reports/README_MARCOWKI_UI_C.md`.
  Baseline `d12d0f6c` (APK 1355); research paused, 0 USD. The workspace is rebuilt as C: house pill ("Marcówki" from the
  registry's new `showcase.short`, a "Demo" badge), Dopasuj and ⋮ at the top, a dock of two matte-glass tiles ("Cały dom",
  "Etapy") that morph (`ui/Dock.kt`, `MorphSurface`, interruptible, 280/220 ms, snaps with animations off) into the Warstwy
  panel (four layer cards, hidden-words line, Widok row with the named views) and the Etapy panel (construction axis,
  preview never saves, stage list; completion by −5/+5 steps and an explicit "Zapisz", no slider). Side rail and bottom
  timeline removed; their panes live on in ⋮ → "Wszystkie widoki, warstwy i wygląd". Grid is a view setting, off at start.
  The whole house is framed by its objects' boxes and centred (`OrbitCamera.frameWhole`): the L-shaped showcase now fills
  ~90 % of the portrait width. MODEL backdrop #1E2329. The 3D renders on demand (no frames at rest). DESIGN.md and
  `.impeccable/design.json` describe C as the one system. Model a66428c8… / scene 680a3f4b… unchanged. **Emulator only**
  (Android 10, TCG): checks in the report §7; phone checklist open. Android JVM 502 green + 3 skipped; mobile-scene 138
  green; lint: the pre-existing DescribingPanel error only. Device tests target the 1355 UI and need rewriting.
- **MARCOWKI-UI (2026-11-26): research paused, priority Marcówki and the Android UI — APK 1355.** OWNER decision of
  2026-11-26 (`BuildPlan-MARCOWKI-UI-START.zip`): no new houses, API reads, roof solvers or Anna II work; paid budget
  0 USD (0 spent). The Master Plan's product catalogue is unchanged; the analyzer campaign can resume from `ebaae1d2`
  (v3.54.21 recommendations in `stage-reports/README_V35421.md`). Report `stage-reports/MARCOWKI_UI.md`, owner note
  `stage-reports/README_MARCOWKI_UI.md`. Baseline `ebaae1d2` (APK 1354). The showcase house is marked in the scene
  registry (`scenes.ts` → `index.json` field `showcase`, one entry): `marcowki-c-v35414` as "Dom w marcówkach",
  a demonstration model; frozen model a66428c8… / scene file 680a3f4b… / contentHash 3dc4d3bb… unchanged (127 scene
  files re-export byte-identical). A clean start opens the showcase; only a house the owner chose is remembered
  (1354's automatic `lastOpenKey` is dropped unless it names a downloaded analysis); the 126 research scenes moved to
  a developer gallery sheet; the top context says one fact per line; "Postęp nieustawiony" is said once; the unset
  timeline names "Projekt docelowy"; landscape puts the timeline header beside the rule (free band for the house
  ~123 → ~261 dp); a foot row names hidden layers with "Pokaż wszystko"; parallel views (elevations, plans, axonometry)
  frame the house's box in the free span — "Z prawej" was cut on the emulator. Impeccable audit round 1: 13/20,
  findings verified adversarially and fixed except the named deferrals; round 2 (with the emulator screenshots)
  confirmed 37 fixes and found 9 more, all fixed — among them a parallel view's eye inside a long low house (the near
  plane cut its front) and gallery scenes writing the showcase's progress (they share its model id; now preview-only). **On-screen check on an emulator
  (Android 10 x86_64, 411 × 914 dp, software CPU and GPU), not on a phone**: the brief's §5 run passed, before/after
  boards delivered privately; Android 14 under software CPU emulation lost system_server to the watchdog, so the
  phone checklist in the report stays open (`ANDROID_UI_VERIFIED_ON_EMULATOR_ONLY`). Android JVM 492 green + 3 skipped;
  mobile-scene vitest 135 green.
- **v3.54.21 (2026-11-25): originals as the reference, one roof system, verification on boards — APK 1354.** Report
  `stage-reports/SOURCE_TO_MODEL_V35421.md`, owner note `stage-reports/README_V35421.md`, ADR
  `docs/ADR-V35421-ROOF-SYSTEM-AND-ORIGINALS.md`, protocol / references / hand-off under `research/source-to-model/v35421/`.
  Baseline = APK 1353 code (`108611e`); frozen before the fresh trial `4c1d1a2`; final code `5d5ea2c` (post-trial fixes,
  the houses they were found on are DEV) + `174e093` (host: a refusal by the books answers BUDGET). One roof system (`reconstruction/v2/roof-system.ts`): roof regions solved
  together — valleys from plane intersections, abutments kept, separate roofs untouched, cross gables without an outline
  step — for the body built from the API read (LOCAL's emission unchanged; the solver is a library for it); pitch / eaves / ridge agreed again after the last change. `form-read/3`: the
  publisher's originals chosen from the package (one elevation per side, plan, section, ≤ 3 perspectives) independently
  of sketches; separate roofs with their own numbers and joins; every property a fate; readback 1.1.x; feature trace
  (omissions by cause) per run; the review sees originals + perspectives + model views. Audit counter-trial: Amber,
  Mindelo, Amarylis get valleys (2 / 4 / 4; Amarylis's second cross gable not built), Eliza's 72° gone (max 22°), Ametyst no longer rotated, Skagen's abutment
  kept, Aletta's garage roof still too flat. **Fresh trial NEW-H (5 houses, 4 publishers, after the freeze; blind,
  3 graders): frozen code closer 2 (Debora T with valleys — roof YES 3/3; Morwa), baseline closer 1 (Osika: the fresh
  read put a side elevation on the wrong side), 2 ties (Anna II, Lyon: both arms wrong).** First results kept; then four
  general fixes (weak side labels, a measured opening held against WRONG_KIND, a flat plate for a main body without a
  pitched roof, the spec reader's flat fall). **Loss kept, not fixed:** Anna II's source body drops LOCAL's interior
  and facade openings (interior walls 26 → 17, exterior openings 39 → 9). Whole app: every code failure fixed at its cause (13 of the inherited 18 vitest
  failures, 5 Android JVM), web e2e 49/49, Android JVM 476 green + 3 skipped; full vitest matrix 4766 green / 5 red (3 need the system Python, 2 `WorkerExecutor` time out only inside the full parallel matrix). Host on the final revision: fresh runs, a repeat of an accepted link with 0 requests and the same bytes, a run without the token with 0 requests — all checks pass; the host found a defect (a refusal by its books at the ceiling failed the whole job as INTERNAL_ERROR), fixed in `174e093` with a causal test and checked live with books already at the ceiling. Stage spend 8.403456 USD; books 64.693909 USD of the same pool (the OWNER reported about 40 USD
  at books 60.360809; about 35.7 USD remain on that basis). `ANDROID_UI_NOT_VERIFIED` (no device).
- **v3.54.20 (2026-11-25): the API's structure description drives the build — APK 1353.** Report
  `stage-reports/SOURCE_TO_MODEL_V35420.md`, owner note `stage-reports/README_V35420.md`, ADR
  `docs/ADR-V35420-STRUCTURE-CONTRACT.md`, protocol / references / hand-off under `research/source-to-model/v35420/`.
  Baseline = APK 1352 code (`af7db0e`); delivered code `108611e`. One typed structure read per house (`form-read/2`:
  storeys, roof kind, ridge, parts, not-volumes, the side of every elevation; numbers with PRINTED / DERIVED / ESTIMATED /
  UNKNOWN) is agreed with witnesses that are not the read (plan storeys, page pitch and height, plan parts, sketched
  gable walls): AGREED / UNWITNESSED are built by the massing solver (wings cut off the outline, hip ↔ gable, ridge axis,
  storeys rule), AGREED storeys and ridge are held against any body in the arbitration, DISPUTED is not taken. Every
  delivered model is read back (`OPENINGS_READBACK`: offset + width + rest = wall length, sill above the level's floor,
  the hand of the wall's start seen from outside; `STRUCTURE_READBACK`). **Held-out NEW-G (4 houses, 4 publishers):
  whole result 1 → 2, exterior useful 1 → 2, interior 2 → 3, none worse; pre-stated expectation (a) NOT met** (form in
  four facts 3 → 3: the one failing house has perspective "elevations" and got no read). DEV (20 houses, same recorded
  sketches): form 13 → 18, whole 8 → 9, but blind "closer to the source" 6 final / 7 baseline / 7 tie. **Regressions of
  this stage kept, not fixed:** Ametyst New rotated (a body hypothesis needing two drawing scales won), Amarylis lost
  its front gable, G6 5 → 3 openings, Aletta's garage roof too flat, a spurious chimney on three houses, Medulin's
  plan-true outline. Process: three freezes (`024e2b7`, `10ce107` after a DEV-batch regression, `108611e` after the host
  kept a wrong LOCAL body); NEW-G models byte-identical between the first held-out run and the graded code. Host on the
  final revision: Skagen live two storeys + garage; reuse 0 requests; no token 0 requests. Stage cost 6.611434 USD, books
  56.290453 of 68.542857. `ANDROID_UI_NOT_VERIFIED`. Next: scale consistency across elevations, recesses with a
  consumer, cross gables as roof elements, entrance doors before the contrast gate.
- **v3.54.19 (2026-11-24): the interior from the plan sheet, openings witnessed by the plan, wider bodies — APK 1352.**
  Report `stage-reports/SOURCE_TO_MODEL_V35419.md`, owner note `stage-reports/README_V35419.md`, ADR
  `docs/ADR-V35419-PLAN-SKELETON.md`, protocol / references / hand-off under `research/source-to-model/v35419/`.
  Baseline = APK 1351 code (`58ff26a`) on the same source bytes. The interior no longer belongs to the body builder: the
  plan skeleton (wall colour, partitions, interior doors, exterior gaps; 0 USD) is built into whichever body stands;
  plan gaps witness doors and are completed from a typed JSON list of an elevation's openings; `GLAZED_WALL` has a
  consumer; stable ids; bodies for any orthogonal outline (exact partition, ≤ 4), in-line split on the plan's wall,
  page height as the witness of the quarter turn; typed form read (`form-read/1`) as a witness of the body arbitration.
  **Pre-registered goal (+2 whole results on a held-out sample) NOT met, twice:** NEW-E on freeze 1 (`4c2c73e`) 0 → 0
  of 3; after round R2 (five general rules found on NEW-E), NEW-F on freeze 2 (`af7db0e`) 0 → 1 of 4, and that one is
  the same body in both codes (a review-drawn entrance). Blind grading of 20 houses (exterior and interior apart):
  exterior useful 6 → 9, interior matching the plan 6 → 18, whole result 2 → 9 (DEV 1 → 6); final closer to the source
  in 15, baseline in 2, tie in 3. What transfers: the interior (NEW-F 1 → 3). What does not: roof kind and storeys
  built from silhouettes (Fabia hip → gable, Skagen two storeys → one, Eliza), LOCAL bodies with flat annexes (Medulin,
  Mindelo), low-contrast windows (Juliusz), openings on multi-body models (Amarylis 17 → 5). Losses kept: Novara no
  longer "useful" (entrance recess), chimneys of Ametyst and Fabia, Medulin and Jeziorko closer in 1351. Owner's JSON
  question measured: openings 38/42 (sketch) vs 40/42 (JSON list); form (roof kind, ridge direction) 13/13 by JSON vs
  9/13 by silhouettes — the form read should become the body builder's INPUT (top recommendation). Host on `01fd2fb`:
  53 checks passed (Alberto, Oban III, reuse 0 USD, no token → 0 requests). Stage cost 11.900462 USD (books 49.679019
  of 68.542857, no open reservation). Matrix 4651: 18 failures in the same 9 files and counts as the v3.54.18 list
  (16 inherited + 2 worker timing that pass alone). APK 1352 from `3095729` (same signer; 22 new scenes first;
  ANDROID_UI_NOT_VERIFIED — no device in the session).
- **v3.54.18 (2026-11-23): facade and body arbitration — APK 1349** (Master Plan v3.54.18). Report
  `stage-reports/SOURCE_TO_MODEL_V35418.md`, owner note `stage-reports/README_V35418.md`, ADR
  `docs/ADR-V35418-FACADE-AND-BODY-ARBITRATION.md`, protocol / references / scores / hand-off under
  `research/source-to-model/v35418/`. LOCAL and the API reading are two hypotheses the source picture arbitrates at
  three levels (element: gate 1.3.0; property: plan-witnessed span; facade adoption; body arbitration 1.1.0), one
  facade consumer with or without LOCAL (roof windows, finishes, palette), observation-fate 1.0.0, wall top = roof
  underside (14 openings of Alberto were in the model and in no view, in the baseline too), executor 1.6.0. Frozen
  trial of 9 houses, 4 publishers (3 known, 3 new with the base code first, 3 blind): **pre-registered goal NOT met**
  (useful miniatures 2 → 2 of 6 by the author, 1 → 2 by the blind grader; blind set 0 → 0 of 3); blind grader: final
  closer to the source in 7 of 9, worse in none; large openings 4/14 → 12/14 (known), 8/17 → 11/17 (new), 4/14 → 8/14
  (blind); one NO_MODEL became a model. Kept failures: Medulin, Mindelo (multi-wing bodies), G6 and Sakura (hip
  roofs), Alberto (crowded front), entrance doors of Alaska and Aurora; interior lost where the body was replaced.
  Host on the final commit: all checks passed (reuse 0 USD / 0 requests; no token → 0 requests), one job FAILED on a
  fresh read (kept). Stage cost 4.951829 USD (books 34.452762 of 68.542857). Matrix 4536: 16 failures, the same 16 as the R3 base list (none new). APK 1349 from `ba41dbe`
  (same signer as 1348; ANDROID_UI_NOT_VERIFIED — no device in the session).
- **v3.54.18 R3 (2026-11-24): the body's frame, its sides and the plan's scale read from the drawings — APK 1351.**
  Report §17; ADR and hand-off sections R3. A body built from the sources stands in the elevations' frame (the entrance
  side is the model's front); side elevations a caption does not tell apart are placed by the openings the plan draws;
  a plan without a measured scale takes one from its own traced outline (two overall dimensions, or the footprint area
  confirmed by the published height). Alaska faces its entrance, G6 has its hip roof on a source body, Aurora has a
  source body. Kept failures: Medulin, Mindelo, entrance doors of Alberto and G6, interiors lost with replaced bodies.
  Blind grader (variants unlabelled, same nine houses — not a fresh blind set): R3 nearer the drawings in 5 of 9,
  worse in none; useful miniatures 2 → 4 (Alaska, Aurora); the pre-registered goal holds for DEV-K + NEW-B only,
  not for NEW-C (0 → 0). No threshold was loosened.
- **v3.54.18 R2 (2026-11-24): roof form and house sides read from the drawings — APK 1350.** Report §16 of
  `stage-reports/SOURCE_TO_MODEL_V35418.md`; ADR section R2; hand-off section R2. Hip roofs are read (a trapezoid on
  the sides along the ridge) and built as four roof planes through the same source gate; a gable end drawn as its
  verge alone is a gable end; the eaves at the wall come from the gable-end wall corner; a turn needs views on both
  axes and the plan's main entrance decides which quarter turn; the plan gaps of a replaced LOCAL body stay a second
  drawing's witness. Kept failures: G6 (hip proposed, source undecided), Medulin, Mindelo, Alberto's entrance door,
  the long sides under a turn (Alaska). No threshold was loosened.
- **v3.54.17 R3 (2026-11-20): overhang, chimneys, heights behind pots, full dimensions — OWNER +40 USD.** Report
  `stage-reports/SOURCE_TO_MODEL_V35417_R3.md`. Elevations registered from the sketch (ground behind pots; eaves or
  ridge checked); SET_ROOF_OVERHANG (verges, eaves capped to clear another body); chimneys fused across views (front/
  rear twins); metric-read/5 (`ends` required — live /4 left Alaska without scale); sketch prompt 2; reviewer prompt
  0.8.0; REMOVE/`absorbs` from sketches; SET_ROOF keeps partitions and roof material. Live (0.958076 USD, books
  29.500933 of 68.542857): Aurora 3 chimneys verified + overhangs ~0.7/0.45 m; Alaska scale SUPPORTED, 2 chimneys,
  windows still wrong (2 KEY); Ballina overhang lost (orientation check, cause open). Matrix 4499:
  16 failures, all in base files. Android app untouched → APK 1348 stays the delivered one.
- **v3.54.17 R2 (2026-11-20): audit closure — no new API, no new APK.** Report
  `stage-reports/SOURCE_TO_MODEL_V35417_R2.md`. Exchange record at receipt (also FAILED jobs; raw ≠ canonical; no
  secret) with offline replay of the first loss; research ledger 2.0.0 atomic on the host lock (multi-process test);
  a body built without LOCAL delivered as an ordinary `LinkAnalysisResult` through the host (controlled test, interior
  NOT_CHECKED); element index 1.0.0 in the reviewer's outgoing message with id binding and counter-trials;
  orientation/measure per body (audit probe AS_LABELLED, Alaska 87° annex no longer proposed, plausibility before the
  command); sketches/gallery of 4 houses × 4 sides, link check 56/0. Open: positive §3 path on a real house
  (views without heights, AXIS_MISMATCH), live `continues`/`resolved` (budget), ≥ 3 rectangles, openings under
  TURNED_90. Books unchanged 28.542857 / 28.854612. Android app untouched → APK 1348 stays the delivered one.
- **v3.54.17 (2026-11-20): body, roof and source binding — APK 1348** (Master Plan v3.54.17, on `9759c07`). Report
  `stage-reports/SOURCE_TO_MODEL_V35417.md`, index `stage-reports/README_V35417.md`, ADR
  `docs/ADR-V35417-MASSING-ROOF-WITNESS.md`, hand-off `research/source-to-model/v35417/HANDOFF.md`. Registry 1.1.0 adds
  BUILD_MASSING / SET_ROOF / SET_OUTLINE on the same executor (1.2.0) and commands: body from the plan outline and
  elevations registered by the plan (no registration↔correction loop), roof form/axis/heights from the drawn roof
  (wrong flat → gable), outline moved as one validated edit with its dependants; region gate (source-gate 1.2.0,
  11.7 ms CPU); witness → target resolver 1.0.0 by body and place (names and roof counts decide nothing; the checkpoint
  probe is refused); orientation hypothesis apart from the vertical; plan-outline read (`plan-outline/1`) for the
  no-model path. Proofs §8 offline with counter-trials (31 tests). DEV: Alaska `roofs: []` → gable (7.48 m vs 7.68 m
  published), live reviewer CLOSED_VERIFIED; Layla: outline read, 3 rectangles → UNSUPPORTED_FORM (named). Ballina
  10-decision replay identical. Host on `14a34bf`: Alaska SET_ROOF delivered (ridge 7.84 m), repeat 0 requests, no
  token 0 requests; trial (Studio Atrium, frozen rule, 3 pre-analysis corrections recorded): Aurora-maxi-ii-bis-sz no
  patch kept, Aurora-midi-ii failed after the metric read (named). Named gaps: ≥ 3 rectangles, hip roofs, host delivery
  of a no-LOCAL model, binder pitch plausibility, failed-job answer recording, live `continues`/`resolved`. Stage
  0.7305 USD; books 28.542857 / 28.854612. Scenes `alaska-host-v35417` (ODDANY), `alaska-dev-v35417` (ROZWÓJ),
  `aurora-maxi-trial-v35417` (PRÓBA) first.

- **v3.54.16 audit fixes (2026-11-20): A1–A4 from the read-only audit of `2de3525`, 0 USD.** A defect keeps one
  identity across looks and closes only by a verified closure or an explicit statement (omission is carried, a
  disagreement between looks is DISPUTED); opening hypotheses are shapes (raked head ends) with exact kinds, judged by a
  polygon gate and a separate fill measure; a printed value witnesses a parameter only as a bound observation (role,
  anchor, picture, body); CLOSED_VERIFIED needs a supporting source measure (else CLOSED_REVIEW_ONLY). Executor / gate /
  sketch channel / quality 1.1.0, review contract 0.4.0 / prompt 0.5.0. Proofs 1–3 and Ballina's sketch channel replay
  identically; the review-loop replay keeps a defect 1.0.0 dropped. No host run, APK unchanged (1347). Report §8–§9
  `stage-reports/SOURCE_TO_MODEL_V35416.md` (verdict narrowed: integration shown, correction semantics partially
  accepted, form/roof outside the shown scope); audit records `research/source-to-model/v35416/audit/`.

- **v3.54.16 (2026-11-19): one correction executor — consultant → operation on an element → model → source measure →
  review of the new revision; APK 1347** (Master Plan v3.54.16, after the Council audit of `5d4321c`). Report
  `stage-reports/SOURCE_TO_MODEL_V35416.md`, index `stage-reports/README_V35416.md`, ADR
  `docs/ADR-V35416-CORRECTION-EXECUTOR.md`, hand-off `research/source-to-model/v35416/HANDOFF.md`. Registry 1.0.0
  (ASSIGN_VIEW, SET_PARAMETER, ADD/UPDATE/REMOVE_OPENING, ADD/UPDATE_CHIMNEY, SET_FINISH, ROOF_FEATURE) on the run's
  canonical model through `@buildapp/commands` / `applyAppearance`; source gate on the original picture instead of the
  0.30 m LOCAL guard; transactions with measure and rollback; sketch channel before the review; quality states apart
  from completion and CAN_REUSE. Proofs: missing window (DEV live CLOSED_VERIFIED), controlled wrong opening repaired
  past the old guard + counter-trial refused, chimney kept / bad window refused independently; extraction without a
  model. Frozen trial (`fae7624`): Layla (ARCHON) no model, 4 sketches; Alaska (Studio Atrium) model, roof form
  UNSUPPORTED. Host E2E on `f75d205` ALL PASSED: 7 Ballina opening corrections committed, delivered and
  CLOSED_VERIFIED (RECOGNIZABLE_PARTIAL), reuse 0 USD / 0 requests, no token 0 requests — after the first host run
  found a strict-schema refusal (fixed, named). Stage spend 1.00064 USD; books 27.812357 / 28.854612. Scenes
  `ballina-v35416` (ODDANY), `murcja-v35416` (ROZWÓJ), TEST pair, `alaska-trial-v35416` (PRÓBA) first.

- **v3.54.15 (2026-11-19): API ↔ analyzer communication — response contract, uncertainty, use of the data in the final
  model; measured prompt caching; APK 1346** (Master Plan v3.54.15). Report `stage-reports/SOURCE_TO_MODEL_V35415.md`,
  index `README_V35415.md`, ADR `docs/ADR-V35415-RESPONSE-CONTRACT-LEVELS-CACHE.md`, hand-off
  `research/source-to-model/v35415/HANDOFF.md`, inventory `research/source-to-model/v35415/INVENTORY.md`.
  Contracts: dimension observation 1.2.0 (role, ft-in), elevation sketch 1.1.0 / parser 4 (fate per element, raw kept),
  strict tools (sticky fallback when the grammar is too large), `stop_reason` named. Levels read by the API on a section
  reach the model through the section's own ladder: Ballina ridge 5.54 / eaves 3.373 (a roof; v3.54.14 had none), fresh
  control Murcja (first result on the frozen code) storeys 2.80 / 4.30 instead of LOCAL's 12.72. Views: side labels bind
  the side; a view the ridge cannot hang falls back to the wall band's corners. LOCAL solver 1.9.0 (vertical label way
  up by ratio to the other axis); `metric-verify/2` shows the API only LOCAL's claims. Sketches: four images of six houses
  with per-property verdicts, gallery and boards (private ZIP). Cache: −19.4 % on four sketches; cross-job reads on the
  host. Host E2E on `5d4321c` ALL PASSED (new job ACCEPT 0.225 USD; same URL reused 0 USD / 0 requests; no token 0
  requests). Stage spend 1.891759 USD of the 3.934654 pool. Scenes `ballina-v35415` (ODDANY), `murcja-v35415` (KONTROLA)
  first.

- **v3.54.14 R2 (2026-11-19): metric consultant with witnesses, automatic sketches with a proportion check, Bakopy
  (DEV) and a new simple house; APK 1345** (Master Plan v3.54.14 R2 in full). Report
  `stage-reports/SOURCE_TO_MODEL_V35414.md`, index `README_V35414.md`, ADR
  `docs/ADR-V35414-METRIC-CONSULTANT-SKETCHES-CHOICE.md`, hand-off `research/source-to-model/v35414/HANDOFF.md`.
  Marcówki: the OWNER's three phone defects fixed in appearance consumer 1.1.0 (joint off the 2 cm grid, occluded
  cells join the wall's partition, no seeds in the registration's uncertainty band); geometry fingerprint unchanged.
  `consult/metric-read.ts`: the API reads every plan and section independently, then checks LOCAL's labels; the
  deterministic resolver corrects only with a CHAIN, SCALE or (1.1.0, after the freeze) FOOTPRINT witness, else
  UNRESOLVED. Bakopy: 8 labels corrected (SCALE), 5 agree, 11 unresolved; small effect on the body (scale already
  STRONG), outline X 14.919 vs 15.00 is a builder loss. Sketches (`elevation-sketch.ts`, `sketch-step.ts`): typed JSON
  drawn locally, checked against levels both readers agree on; Bakopy 3/4 accepted → a chimney and timber finishes;
  `choose.ts` keeps wall tones on sides with no accepted sketch. Bakopy L0/L-M 12/4/3, L-MS/DELIVERED 12/6/1 of 19.
  New house Lipińscy Ballina: first run on the frozen code `d2a30a6` refused (kept); after the freeze the page's
  footprint witnessed the API's 1365 × 815 → model 13.65 × 8.15 exactly, no roof (heights only from the API), 8/2/9.
  Host: accepted consulted revisions (`accepted-consult.ts`) — a second run of the same URL replays at 0 USD.
  Scenes `marcowki-c-v35414` (ODDANY), `bakopy-v35414` (ODDANY, DEV), `ballina-v35414` (CZĘŚCIOWY) first.
- **v3.54.13 (2026-11-19): finish outlines, protection of geometry, four automatic elevations; APK 1344** (Master
  Plan v3.54.13 in full). Report `stage-reports/SOURCE_TO_MODEL_V35413.md`, index `README_V35413.md`, ADR
  `docs/ADR-V35413-OUTLINES-AND-PROPERTY-ARBITRATION.md`, hand-off `research/source-to-model/v35413/HANDOFF.md`.
  Cause of the colour steps: LOCAL's finish reader samples one horizontal band per storey (1-D runs), the contract held
  only a rect, storeys were estimated apart. Model schema **1.9.0**: `SurfaceRegion.outline` (simple polygon in the
  face's (a, b) inside its rect) and START/END under an explicit version (migration restates the v3.54.12 end caps
  written under 1.8.0; candidates and owner models resealed, every scene's meshes unchanged). Appearance module
  (`analysis-service/src/appearance`): AppearanceObservation 1.0.0, a local sketch reader, the consumer (outline
  registered once on the elevation, split among surfaces the compiled scene shows; geometry fingerprint enforced),
  per-property arbitration (RETAINED/CORRECTED/UNSUPPORTED/UNRESOLVED, witness check). Gate: lost 2.20 because its
  only witness was the original front; C keeps 2.20, B-guarded RETAINED. Delivered `marcowki-c-v35413`: LOCAL A
  geometry, outlines from the OWNER's sketches (front, rear) and the API reading (sides): identity 14/14, zones 14/14,
  16/16, 27/27, pixel agreement 0.956/0.953 (A 0.739/0.771), timber continuity 0.992 (A 0). C-live: four originals →
  JSON outlines, 4 requests, 0.04623 USD (books 23.854612 / 24.11036), four-side check 7/7, rear weaker (0.839).
  Counter-trials incl. a 0.5 m shifted edge (zones 14/14, boundary F1 0.28). Pallas: manual outline through the same
  consumer, fingerprint unchanged (MANUAL_DIAGNOSTIC). APK 1344 (arm64, preview signature); ANDROID_UI_NOT_VERIFIED.

- **v3.54.12-REAL (2026-11-18): the OWNER's colour sketches through the real LOCAL; confirmed barriers repaired behind
  flags; the H wall-cap strip fixed; APK 1343** (resume ZIP with the four images and Master Plan v3.54.12, copied in
  full to `docs/MASTER_PLAN.md`). Code `59b9af1`, scenes `11186ca`. Report addendum REAL_OWNER_INPUTS in
  `stage-reports/SOURCE_TO_MODEL_V35412.md` (ch. 8–15; the BLOCKED_INPUTS history kept). Pairing: front original and
  rear sketch MATCH; registration: the front sketch is 8.9 % taller than its width says (PROPORTIONS_CHANGED), the rear
  CROP_AND_SCALE. LOCAL on unchanged sketches: B 13/14 recognisable (front loggia lost), 16-feature 11/15, B1 the same,
  B2 = A. First wrong decisions: elevation registration (one scale; ground −0.98 vs −0.32 m, +3.06 lands 0.45 m high,
  the fascia reader drops the band) and the finish reader reading ground-storey recesses only. Experimental flags,
  OFF by default (A byte-identical): `elevationVerticalFromDatums`, `upperStoreyFinishes`. B-both (sketches + both
  flags) 14/14, zone points 14/14 (A 12/14), 27/27, 16-feature 15/16 (garage door head 2.75 vs 2.25). Counter-trials:
  palette swap keeps the architecture (zones 11/14); a sketch without the frame loses the frame (NOT_RECOGNISABLE) —
  colour does not create architecture. Surface region `face: START|END` (wall end cap; additive) and H builder 0.8.0
  finishing exposed caps: the 0.40 m light strip is dark; H v3.54.12 differs from v3.54.11 only by six cap regions;
  regression R-DEV/R-CNEW/LAr SAME. Product default stays A; B-both is the experiment scene. APK 1343 (arm64, preview
  signature, `a40528a5…`): scenes "H v3.54.12 (czoło ściany)" and "LOCAL + szkice OWNER-a (eksperyment)" first, the
  1342 scenes byte-identical; ANDROID_UI_NOT_VERIFIED. Automation (OWNER's target: an image tool/API turns all four
  elevations into colour sketches): proposal only, ~0.3–0.9 USD per house (Claude read-to-SVG with local render, or
  Gemini 3.1 Flash Image edits), fixed palette, registration and identity gates, cross-side consistency; nothing bought,
  0 USD spent.

- **v3.54.12 (2026-11-18): colour sketch as LOCAL input and a recognisable miniature — prepared, experiment B not
  run** (prompt v3.54.12; no Master Plan v3.54.12 attached, so `docs/MASTER_PLAN.md` stays v3.54.11 and the OWNER's
  §0 decision — a recognisable miniature is the visual goal; accepted simplifications such as the garage door nearer
  the wall edge; mirror, missing wing, other roof or lost frame destroy identity — is recorded in
  `docs/ADR-V35412-MINIATURE-AND-METRIC.md`). The four OWNER images named in the prompt were not in the session; no
  substitute was used. Added (research only, production unchanged, 0 USD): identity card
  `research/source-to-model/v35412/identity-marcowki.json` (14 features, 6 critical — earlier stated as 5 by mistake, the card unchanged —, executor-proposed tolerances,
  written before scoring), `visual-miniature.py` (VISUAL_MINIATURE separate from METRIC_EVIDENCE), `match-picture.py`,
  `register-sketch.py`, `sketch-package.ts`, `run-sketch.sh`, `SKETCH_PROTOCOL.md`. Baseline: LOCAL A, LOCAL delivered,
  H v3.54.11 RECOGNISABLE 14/14; H v3.54.10 13/14 (dark band missing); v3.54.11 white-fill control NOT_RECOGNISABLE
  (both frames). Found: the 0.40 m end face of `w-main-1` shows light between entrance and garage in both H scenes
  (finish regions host only OUTER/INNER faces) — named. No new APK; APK 1342 stands.

- **v3.54.11 (2026-11-18): APK with the real H, finish on the right element, LOCAL on image layers** (prompt
  v3.54.11 with Master Plan v3.54.11 copied in full to `docs/MASTER_PLAN.md`). Code `38592f7`, `caecb9a`, `84de494`,
  `d88f13c` (APK 1342 built from it). Report `stage-reports/SOURCE_TO_MODEL_V35411.md`, OWNER index
  `stage-reports/README_V35411.md`, ADR `docs/ADR-V35411-ELEMENT-FINISH-APK-IMAGE-LAYERS.md`, hand-off
  `research/source-to-model/v35411/HANDOFF.md`. What exists now: sealed scenes "Marcówki — H po naprawie v3.54.11"
  (`35602721…`), "Marcówki — H v3.54.10, kandydat" (`826085f5…`, the ZIP's replay model) and "Marcówki — LOCAL oddany
  przez host" (`36f522a4…`) listed first; scene-list tests read the shipped index. APK 1341 (two scenes) and 1342
  (three; arm64, preview signature v2, SHA-256 `8cbad72d…5242`) verified after extraction; ANDROID_UI_NOT_VERIFIED.
  D53: a finish zone covering ≥ 60 % of a portal band's face is that element's finish (whole FASCIA member);
  `ELEMENT_FINISH_CONFLICT`, `ZONE_BODY_SPAN`, `ELEMENT_FINISH_PARTIAL` said; the gable frame stays light; document
  0.7.0, resolver 0.8.0, builder 0.7.0, house path 0.7.0, model schema unchanged. Zone points on the H scene 11/14 →
  14/14; scorer v1.1 (portal soffit 2.261, truth 2.28) beside v1 (2.781 = garage roof plate). Image layers (A / B-auto
  / B-mask, sky-fill causal trial; Marcówki, Frizeach, Pallas, Oslo): no B variant improves LOCAL; the hand mask equals
  the originals, the automatic white fill erases Marcówki's white gable frame; no preprocessor in production, C and the
  API region reading not run. 0 USD; books unchanged 23.808382 of 24.11036 USD. Private package
  `/home/user/BuildPlan-V35411-Private.zip`.

- **v3.54.10 (2026-11-18): one versioned reading contract, the right windows, consistent elevations** (prompt
  v3.54.10; the Master Plan v3.54.10 arrived after the report and is copied in full to `docs/MASTER_PLAN.md`;
  reconciliation with D48–D51 in report §16). Code `397a809`
  (live job host), `d43eebe`, `62350cc` (final host). Report `stage-reports/SOURCE_TO_MODEL_V35410.md`, OWNER index
  `stage-reports/README_V35410.md`, ADR `docs/ADR-V35410-READING-CONTRACT-OPENINGS-ZONES.md`, hand-off
  `research/source-to-model/v35410/HANDOFF.md`. What exists now: reading contract 0.5.0 (`contract.ts`: answers
  conformed to the tool schema they were asked with, nested too, NON_STRICT and replays included; raw answer kept beside
  the normalised one; one migration JSON_TEXT@1; stable opening ids from the program's order, answer order kept for
  older recordings; capability inventory); new steps DETAILS (opening contour FRAME/GLASS/EXPOSED, hidden part,
  mullions/transoms/leaves, finish zones, chimneys) and STOREY (per-storey partitions, doors, rooms, stairs, voids,
  printed opening callouts); consumers: callouts bound to the opening of that wall and storey (width/height PRINTED;
  a raked glazing keeps its high-end jamb), divisions as read, glass-only trace widened by a frame profile (ESTIMATED),
  hidden raked ends ESTIMATED, finish zones as surface regions in style `low-poly@1` (presentation only; overlaps of
  different finishes undrawn and named), gable-view chimneys fused with the side view, plan interiors merged into the
  LOCAL import without removing it; review round 1 adds storey plans beside the model's storey cut and crops of the
  bound callouts; ops SET_OPENING_DETAIL / SET_ZONE / REMOVE_ZONE. Document 0.6.0, resolver 0.7.0, builder 0.6.0,
  house path 0.6.0, model schema unchanged; scorer v3. Marcówki GE, one live job (10 requests, 0.508982 USD): all
  three raked glazings within tolerance (rear 2.34 × 6.09 PRINTED, low ends 1.068 after review), terrace 2 leaves,
  16 finish zones, attic 8/9 source rooms; open: frame band read 0.98 vs 0.82, chimneys 0/2 (side view reads them as
  OTHER), ground plan not registered (gross outline, 87.6 % < 90 %) so callout 470/230 and the ground interior from the
  plan did not enter; LOCAL delivered (27/27), H-PO 21/27. Final host E2E on `62350cc` ALL CHECKS PASSED, reuse 0 USD,
  no-token no requests. Books 23.808382 of 24.11036 USD. Private package `/home/user/BuildPlan-V35410-Private.zip`.
  No APK.

- **v3.54.9 (2026-11-18): one metric, the interior of every storey, exact glazing** (prompt v3.54.9 with Master Plan
  v3.54.9 copied in full to `docs/MASTER_PLAN.md`; code `39fec90` — final host built from it). Report
  `stage-reports/SOURCE_TO_MODEL_V3549.md`, OWNER index `stage-reports/README_V3549.md`, ADR
  `docs/ADR-V3549-METRIC-INTERIOR-GLAZING.md`, hand-off `research/source-to-model/v3549/HANDOFF.md`. What exists now:
  house document 0.5.0 with a top-level `interiorSource` (LOCAL's partitions, doors, rooms, stairs, slab openings per
  level) and `geometry.interior` placed by `resolveInterior` only through a checked transform (one scale, mirror decided
  by outline overlap then exterior openings/doors, levels by elevation, partitions snapped to inner faces, room ids
  kept; metric conflict / no registration / undecided mirror → `NOT_BUILT` with the reason); the builder consumes it
  (INTERIOR partitions, doors, rooms with holes, stairs, slab openings); interior checks have scope `INTERIOR` and never
  fail the exterior or move the choice; an OVERALL dimension compared with the walls its ends stand on unless a body
  lies beyond them; a sill hidden by a railing taken at the balcony floor (ESTIMATED); review states APPLIED / IMPROVED
  / WITHIN_TOLERANCE / VERIFIED_IN_SCOPE with a final measure on the delivered scene, MATCHES-with-open-defects logged;
  recorded review answers rebound only to their own reading (`legacyRevisionOf`; Pallas garage roof restored); model
  schema 1.8.0 (`GABLE_FRAME`) with an explicit 1.7.0 restatement; resolver 0.6.0, builder 0.5.0, house path 0.5.0;
  scorer v2 (head ends at their places + angle, interior per storey vs source rooms). Marcówki GE: H-PO 22/27 with 44
  interior elements (7/10 + 6/9 source rooms matched), LOCAL 27/27; final host E2E ALL CHECKS PASSED — the description
  passes its own checks (15/0, 13.52-vs-12.60 gone), LOCAL delivered on fewer contradictions, reuse 0 USD, no-token job.
  Open: H frame band +0.11 m and high head ends −0.24 m (reading), reviewer not yet given storey plans. Books 23.2994 of
  24.11036 USD.

- **v3.54.8 (2026-11-17): API parameters to final geometry** (prompt v3.54.8; Master Plan v3.54.8 written into
  `docs/MASTER_PLAN.md` from the prompt, the plan file was not attached; revisions `86fd69f`, `05faa4e` — final host
  built from it). Report `stage-reports/SOURCE_TO_MODEL_V3548.md`, OWNER index `stage-reports/README_V3548.md`, ADR
  `docs/ADR-V3548-API-PARAMETERS-TO-GEOMETRY.md`, hand-off `research/source-to-model/v3548/HANDOFF.md`. What exists now:
  reading contract 0.4.0 (railing infill and top row, each frame leg's own end row, `PORTAL_BAND`), document 0.4.0,
  resolver 0.5.0, builder 0.4.0, house path 0.4.0; railing infill typed with READ/NOTE/DEFAULT/UNKNOWN (bars only as a
  named convention); the gable frame as one `WallPanel` role `GABLE_FRAME` (band along the planes, joined at the ridge,
  roof stopped behind it), legs ending independently (return → ground, own row, the slab that reaches it — carried
  under the leg, railing stops at its face — or a lower roof; else held); the portal band only over the open front;
  eaves flush with a frame when their overhang is a default; the data-boundary check `facade-values-built`; the review
  judged per corrected property (APPLIED vs IMPROVED, neighbours kept), a round log, unasked close-ups of the frame;
  the tool variant recorded; a detailed façade metric (27 rows, fault injection) beside the historical 16. Marcówki GE:
  H from L1 8/27 → 16/27, live read after review 21/27 (15/16), LOCAL 27/27 and delivered. Final host E2E ALL CHECKS
  PASSED (LOCAL kept, reuse at 0 USD, no-token job, boundary PASS). Books 22.937928 of 24.11036 USD.

- **v3.54.7 (2026-11-17): elevation fidelity and a verified repair** (OWNER brief v3.54.7, Master Plan v3.54.7 at
  `docs/MASTER_PLAN.md`; revisions `c973a6a` model/review/choice, `c03b7cd` house path 0.3.0, `59d115e` LOCAL protection
  and one outline definition — final host built from it). Report `stage-reports/SOURCE_TO_MODEL_V3547.md`, OWNER index
  `stage-reports/README_V3547.md`, hand-off `research/source-to-model/v3547/HANDOFF.md`. What exists now: the gable frame
  as its own element (verge members from the elevation's band, legs, depth from the plan's returns or a 0.30 m display
  assumption), outline steps narrower than two walls built as returns, shallow jogs straightened (said), a balcony or
  loggia over a recess = a slab in it without supports, RAKED / POINTED glazing heads (a triangle's corner cut at 0.30 m,
  a door under a shaped head glazed); reading contract 0.3.0 (frames, loggias, heads); a scene ruler of characteristic
  features per side for any model; the review as data — source and render of each side in the elevation's registered
  frame (hashes), close-ups, defects with region/weight/addressee, corrections judged on their region (`NO_IMPROVEMENT`,
  `HOST_FIRST`, `MEASURED_PRESENT`), a targeted re-reading after an empty `DIFFERS`, depth shading and edges in the side
  render; the choice holds LOCAL and the description to the same features (D41), protects features LOCAL built, compares
  walled floor on both sides; every delivered model carries `QUALITY_*` (D40), kept with the accepted revision. Marcówki
  GE against the sealed truth (16 features): LOCAL 16/16, H v3.54.6 2/14, H v3.54.7 13/16 (live L1), 11/16 (host read);
  LOCAL delivered (`LOCAL_MEETS_SOURCE`, `FEATURES_CHECKED`). Alaska: pointed gable glazing and frame built (was a
  rectangle). Regression (14 houses, saved answers): no decision changed; Kardamon and Pallas better; no lost opening.
  Host E2E on `59d115e`: ALL CHECKS PASSED (reuse at 0 USD with the same model and quality). Named limits: portal band
  (not in the reading contract), slab under a return starting above it, Pliszka garage division, reading repeatability;
  full vitest: 16 environment failures as in v3.54.5. Stage 1.39149 USD (26 requests); books 22.047354 of 24.11036 USD.
  ANDROID NOT_VERIFIED.
- **v3.54.6 (2026-11-17): debug from the source to the delivered model, repeatability on Marcówki GE** (OWNER brief
  v3.54.6, Master Plan v3.54.6 at `docs/MASTER_PLAN.md`; revisions `54d31f6` fixes, `f9cb3ef` accepted revisions — host
  built from it). Report `stage-reports/SOURCE_TO_MODEL_V3546.md`, OWNER index `stage-reports/README_V3546.md`, hand-off
  `research/source-to-model/v3546/HANDOFF.md`. Diagnosis on the saved v3.54.5 answers, first loss named per defect:
  Pliszka's "printed" 6,71 m was the page's building height echoed on the plan (no section exists) — one height
  definition now (`heightAgainstFigure`: the figure is the top above the terrain; without a terrain mark, a 0–1.2 m band);
  elevations register on the visible part of a body or on their outer ends at the set's scale (inner misses named,
  `ELEVATION_INNER_ENDS_OFF`); a gable glazing is one opening with its transom and a head lowered under the wall's top
  within the opening rule; when the 24-picture limit chooses, renditions of one picture are one and unlabelled drawings
  go before renders (Mirabelka: 0/9 → 9/9 openings on a fresh read); review statuses name the first loss
  (`HELD_BY_DEPENDENCY`, `CAPABILITY_MISSING`, `NO_CHANGE`); the LOCAL/described choice holds both compiled models against
  the same registered elevations (openings per side), with one height rule, an unverified metric as a partial preview and a
  re-measure of the delivered revision (D38). On the same saved answers Pliszka is 4/4 sides, 10/11 openings, 0 false
  (v3.54.5 delivered LOCAL with 17 false); no house lost an OK opening in the regression (8 confirmation × 2 answer sets,
  6 DEV). Marcówki GE: three fresh readings of identical bytes → three models (first difference at the first answer);
  each replayed twice → identical; LOCAL (11/11) kept in all three. **Accepted revisions (D39)**: the answers of the
  reading whose house was delivered are kept under a binding (variant, pictures and roles, versions, settings) in the
  host's private store and replayed by the next allowed job — host E2E: second job 0 requests, same model. Books 20.655864
  of 24.11036 USD (this stage 1.379534, 26 requests). Named limits: Alaska's wall columns read with the terrace frame
  (4 false openings), outline steps narrower than two walls (Marcówki portal), plan body division by eye; ANDROID
  NOT_VERIFIED (only the contract snapshot resource recaptured).
- **v3.54.5 (2026-11-17): complete facades, exact openings, source-based choice of model** (OWNER brief v3.54.5, Master Plan
  v3.54.5 at `docs/MASTER_PLAN.md`; frozen candidate `627e4f1`, seal `ce16267`). IMPLEMENTATION_COMPLETE; HOST_INTEGRATION_VERIFIED
  on a build of the final revision (Oslo and Wena described, Frizea LOCAL kept, a job without the token at 0 USD);
  FACADE_COVERAGE, OPENING_GEOMETRY and SELECTION verified on DEV, partly on new houses; **TRANSFER_EVIDENCE: no** — the
  frozen confirmation on 8 new families (6 publishers) improved the delivered house on 2 of 8 (Anodach, Alaska) with one
  critical regression (Pliszka, roof); ANDROID NOT_VERIFIED (no APK). Report `stage-reports/SOURCE_TO_MODEL_V3545.md`,
  OWNER index `stage-reports/README_V3545.md`, hand-off `research/source-to-model/v3545/HANDOFF.md`.
  What exists now: house document 0.2.0 with a register of the four sides (from the source picture to the built wall,
  `NO_SOURCE … READ_COMPLETE`, build state) and five separate statuses; the reader asks for every sent and undescribed (or
  hollow) elevation alone, with a one-elevation tool and a smaller tool when the provider refuses a grammar; openings fitted
  by `fitOpening` (EXACT / ADJUSTED / APPROXIMATED / not cut; a printed width is never trimmed; refit against the kernel's
  clear stretch), panels of one opening merged, ±0,00 from the middle of the picture's anchors; the scene measure of every
  hole and a post-compile check; review corrections as transactions; the LOCAL/H choice holds both against the section's
  supported ridge mark and printed floor levels, with decision codes, partial previews and the superseded LOCAL kept beside
  a replaced exterior (`/v1/analyses/:id/superseded`); a versioned per-opening scorer (`v3545-detail/1`).
  Known gaps: the choice does not hold LOCAL against registered elevations (roof form, openings); unlabelled elevations cut
  by the picture limit are reported as NO_SOURCE instead of NOT_SENT; the new reading adds false openings on new houses.
  Spend 4.822834 USD (113 requests); books 19.27633 of 24.11036 USD.
- **v3.54.4 (2026-11-17): the whole-house description** (OWNER brief v3.54.4, Master Plan v3.54.4 at `docs/MASTER_PLAN.md`,
  ADR `docs/adr/ADR-V3544-WHOLE-HOUSE-DESCRIPTION.md`; IMPLEMENTATION_COMPLETE, BUILDER_VERIFIED_IN_SCOPE,
  HOST_INTEGRATION_VERIFIED locally, QUALITY_GAIN on DEV, TRANSFER_EVIDENCE confirmed by the frozen criterion — improved
  whole exterior on 5 of 8 new houses, 4 publishers, 0 critical regressions — with a faithful exterior on 1 of 8;
  ANDROID NOT_VERIFIED, no APK). Report `stage-reports/SOURCE_TO_MODEL_V3544.md`, OWNER summary
  `stage-reports/README_V3544.md`, hand-off `research/source-to-model/v3544/HANDOFF.md`.
  What exists now: one versioned house document (`buildapp.house-document` 0.1.0: observations in picture pixels, agreed
  geometry in metres with a basis per number, verification with per-parameter consumers and holds); a deterministic
  resolver and a polygon builder that emits kernel commands directly (bodies of different heights with butt junctions,
  bays, roofs per body, wall dormers by shared topology, openings in real walls, rooflights, chimneys, balcony on posts);
  a whole-house reading by the API in controlled steps with strict tool grammar; a review of the built scene with typed
  corrections accepted one by one; a decision between the described house and LOCAL on source facts (LOCAL stays where
  it meets them); the host pilot `ANALYZER_HOUSE_DESCRIPTION=pilot` storing `house.json` beside the result. LOCAL: a level
  mark above the published building height is not used (solver 2.45.0; the cause of the 18 m Gracja).
  Known limits: openings (3/8) and dormers (2/8) do not transfer yet; in 3 of 8 confirmation houses the API described one
  of four elevations (a one-time follow-up request was added after the confirmation and is not confirmed on new houses);
  plans without printed dimensions give an estimated scale or no geometry; the described house is an exterior only.
  Spend 4.490274 USD (95 requests); books 14.453496 of 24.11036 USD.
- **v3.54.3 (2026-11-16): the full correction loop, source → analyzer → model** (OWNER brief v3.54.3, Master Plan v3.54.3 at
  `docs/MASTER_PLAN.md`; IMPLEMENTATION_COMPLETE, HOST_INTEGRATION_VERIFIED locally, QUALITY_GAIN on DEV, TRANSFER of quality
  NOT_CONFIRMED, ANDROID NOT_VERIFIED; no APK). Report `stage-reports/SOURCE_TO_MODEL_V3543.md`, OWNER summary
  `stage-reports/README_V3543.md`, protocol sealed at the freeze (`stage-reports/artifacts/v3543/PROTOCOL_V3543.md`),
  `CAPABILITY_GAPS.md`, `INTERVENTIONS.md`. Frozen candidate `aabc044` (solver 2.44.0). Behind the same flags; default path
  unchanged (A1 = A0 on 10 DEV houses).
  - **One metric revision.** A consulted scale is the scale every chain is read at (`solveFrameMetric` `consultedScale`);
    consulted dimensions become frame chains; `metricCoherence` is the property check (Aksamitki: 19 of 19 dependents stale
    before, 0 after).
  - **Acceptance by the corrected property.** No scale gain required for a geometry correction; the outline is compared with
    the printed dimension that frames it (MATCHES / SHORT / BEYOND, one wall), not a share of the house.
  - **Model check that changes the model.** The consultant is shown the built revision beside the drawings; a `ROOF_FEATURE`
    in an elevation's pixels is bound to shares of the host wall and built by `applyRoofFeatures` (a dormer, stable id), the
    rebuilt revision is looked at again, a rejected feature is taken out. Second family: `CLASSIFY_BOUNDARY` → glazed-end
    closure. The consumed result carries `sourceCheck` (per-axis statuses, corrections, known defects) and `consultation`.

  Measured live (Sonnet 5.5, 77 requests, 3.72 USD; books 9.96 USD cumulative):
  - DEV (10): Aksamitki refusal → model with the dormer over the entrance built and reviewed (bay still missing, named);
    sp318422 refusal → model exactly 46'-0" × 31'-5"; Supertunie refusal → model (depth exact, width −0.58 m, named);
    Kukliki and Torenie protected; Madera kept and marked as contradicted by its printed dimensions (quantities off).
  - CONFIRM8 (8 new families, 4 publishers, first frozen result): dormers detected 5 of 5, built 3, matched by the scorer 1;
    0 houses corrected by the sealed criterion; no feature on 3 negatives; one refusal → model without its garage whose
    outline status wrongly read MATCHES. Two dormers stand right on their body in a model that is mirrored or lacks a wing.
  - Host: three jobs and a no-token job through `POST /v1/analyses` on the frozen build, 27 checks passed.

  Next (the report's three decisions): order the loop so no feature is built while an identity / handedness / body / scale
  finding is open, and compare the BUILT footprint in the outline status; elevation registration as its own step, then
  openings and roof forms; plan composition at the true scale and missing bodies.

- **v3.54.2 (2026-11-16): the API as a consultant and controller of the analyzer** (OWNER brief v3.54.2, Master Plan
  v3.54.2 at `docs/MASTER_PLAN.md`; PILOT_EXECUTED, INTEGRATION_VERIFIED in the service path, QUALITY_GAIN no, TRANSFER_EVIDENCE
  partial, ANDROID NOT_VERIFIED; no APK). Report `stage-reports/SOURCE_TO_MODEL_V3542.md`, OWNER summary
  `stage-reports/README_V3542.md`, protocol sealed before any call (`stage-reports/artifacts/v3542/PROTOCOL_V3542.md`),
  `CAPABILITY_GAPS.md`, `INTERVENTIONS.md`. Built behind flags (default path byte-identical):
  - `consultAnalysis` (analysis-service `consult/`): LOCAL → problem from the analyzer's own evidence → API (literal reading,
    then local context; `get_source_region`) → validator → consulted label readings (`source-metrics/consulted.ts`) and
    consulted whole dimensions snapped to the plan's strokes (`consulted-spans.ts`, ft-in parser, two-line agreement,
    never over a settled scale) → full re-run → `compareRuns` ACCEPT/ROLLBACK; post-build check (4B) read-only.
  - Host: `ANALYZER_CONSULTANT=pilot` replaces the house reader (global description never on this path).

  Measured live (Sonnet 5.5, 50 requests, 1.99 USD; books 6.24 USD cumulative):
  - every reading checked against the source was correct;
  - plan scale settled where LOCAL had none on 5 houses;
  - 0 houses improved in scored geometry: with the true scale, plan composition refuses (Supertunie, Aksamitki, Madera 49 %
    coverage), so the transaction rolls back or the refusal stands;
  - 1 false acceptance on confirmation (sp318422: refusal → model, depth +67 %; the acceptance rule checks the scale, not
    the extent);
  - Kukliki scale verified with the model unchanged;
  - 4B found real defects on 5 of 6 models (garage, terrace closed as a box, swapped elevations) with no false alarm on
    the control.

  Post-confirmation development (labelled separately; the 4 CONFIRM_KNOWN houses are development data now; replays of the
  recorded answers, no new API calls):
  - Candidate 2: extent check in `compareRuns`. sp318422's false ACCEPT → ROLLBACK; DEV unchanged.
  - Candidate 3: `axisLadder` Fix 1 from `stage-reports/artifacts/v3542/PLAN_COMPOSITION.md`, gated on
    CONSULTANT_VALIDATED, default path byte-identical.
  - Candidate 4: extent tolerance 10 %, chosen after seeing Aksamitki. Aksamitki goes refusal → model 12.32 × 8.82 m (NEAR,
    IoU 0.881, ridge ✓, reproducible), which is tuning, not transfer evidence; sp318422 is still rolled back (+15 %).
  - Fix 2 (glazed end) and Fix 3 (consulted spans as overall chains) are prepared as patches, not applied: they need unseen
    houses.

  Android (parallel agent, `7f9b566`): six house looks (Przytulny, Wieczór, W słońcu, Techniczny, Prześwietlenie,
  Światłokopia), appearance only, plus proposals in `apps/android/LOOKS_PROPOSAL.md`. JVM tests green except 4
  pre-existing scene-list failures (005T scenes from `074d6ae`). On device NOT_VERIFIED; no APK.

  Next: a fresh confirmation set (new families, live readings) for candidates 2–4, then Fix 3 → Fix 2 behind the pilot with
  S30 + FINAL regression (report addendum).
- **v3.54.1 (2026-11-16) — Claude API reader measured live, hybrid H1, product path (OWNER brief v3.54.1, Master Plan
  v3.54.1 at `docs/MASTER_PLAN.md`): CHECKPOINT, target partly met; no APK (no app change; APK 1339 stays current).**
  Report `stage-reports/SOURCE_TO_MODEL_V3541.md`, AI map `stage-reports/artifacts/v3541/AI_MAP.md`, protocol sealed
  before any call (`stage-reports/artifacts/v3541/PROTOCOL_V3541.md`). Found and fixed in production: the live house
  reader could never return a description (the API refuses the description schema as a strict output format —
  "compiled grammar is too large"); it now asks through one non-strict answer tool (reader 0.3.0) and admission drops a
  colour not stated / a malformed inventory entry by name instead of refusing the house (description 0.2.1); a storey
  height from the drawings is floor to floor only (one-floor models passed their ridge height, 5.72–7.34 m); builder
  0.8.0 holds a measured complete outline axis by axis; `analyseLink` `readEveryModel` behind the host switch
  `ANALYZER_HOUSE_READER_EVERY_MODEL=on` (off by default). Measured: live B on 30 projects (S30, 8 publishers) 29/30
  models vs LOCAL 14/30, but 4 critical regressions vs LOCAL; C (crops) not adopted (within B's run-to-run spread);
  H1 vs the pre-stage product path: +1 (Torenie 3 E), 0 regressions on S30. FINAL 12 (archon, domywstylu, monsterhouseplans,
  houseplans; drawn by seed, references sealed first): models 5 → 12, size OK/NEAR 2 → 8, mean IoU 0.68 → 0.86, 9 improved
  houses at all 4 publishers, **2 critical regressions** (Kukliki: a correct unanchored LOCAL model replaced by the
  gate; Madera ridge) — the gain is the repaired reader in the v3.53 gate; H1's own mechanisms had 0 FINAL activations.
  Cost 4.11036 USD usage-priced (132 requests; ≈ 0.06 USD and ~20 s per house), ledger
  `research/ai-assist/spend-ledger-v3541.json`. NEXT: make the description's bodies agree with its own printed overall,
  and keep an unanchored LOCAL model whose extent agrees with that print (Kukliki, plan5-737, lipinscy-pl-1). The OWNER's
  key was pasted in chat: kept outside Git, recommend revoking it. Android NOT_VERIFIED.
- **v3.54 (2026-11-15) — whole analyzer, generalisation and strategy comparison (OWNER brief v3.54, Master Plan v3.54):
  CHECKPOINT, no production change, no APK 1340; APK 1339 stays current.** Report `stage-reports/SOURCE_TO_MODEL_V354.md`,
  module map `stage-reports/artifacts/v354/MODULE_MAP.md`. Set: 30 projects, 8 publishers (archon.pl, architecturaldesigns.com,
  dobredomy.pl, domoweklimaty.pl, extradom.pl, houseplans.com, lipinscy.pl, studioatrium.pl), DEV 13 / HELD 10 (seen, untuned) /
  FRESH 7 (4 never-analysed ARCHON families + studioatrium.pl wholly held out); protocol and references sealed before the runs
  (private). Findings: LOCAL (A) builds 14/30 models (7 usable by the narrow proxy), 16 refusals; outside ARCHON every refusal
  (11/21) stops on the metric (dimension lines not found, ft-in labels refused by the digit-only decoder, plans printing no
  dimensions) and, with a scale from published figures, the outline fails next (NO_OUTLINE / SIDES_DISAGREE /
  WALL_THICKNESS_IMPLAUSIBLE). In the 1338/1339 corpus the walled envelope is 3 of 56 refusals; 30 are readings refused in
  arbitration/layout. Diagnostic I3 (accept-best, never committed): the resolver holds readings at the printed overall size to
  the centimetre (Goldstary 2, Surfinie 2, Santany) and cannot confirm them independently. AI gate: every non-ARCHON local
  model reaches the reader; no ARCHON model does, even with 15 % of the outline missing (Torenie 3) — confirmed on saved
  results with the product's own `drawingsWeaknesses`; nothing from the reader can enter the local path. Strategy B (recorded
  S53 descriptions replayed through builder 0.7.0, no call) on the same 12 pages: 10 models / 5 usable vs A 3 / 1; B's sizes
  are off 12–30 % on 4 of 10. C, D and B live: NOT MEASURED (no API key in the environment, ledger billing UNCONFIRMED; no API
  or CLI call made). Variant V1 (plan resolver 1.7.0, `PRINTED_OVERALL`: a wall-witnessed reading at the overall size another
  copy of the plan prints): cause test red on 226c9ac / green, counters green, regression 38 corpus houses where the resolver runs: 36 identical, 2 changed, 0 new refusals, activations
  Goldstary 2 and Santany (refusal → model at printed size), correct non-activation on FRESH Saponarie (pergola counted in the
  best reading) — **rejected by the frozen criterion (0 HELD/FRESH activations)**, code reverted, patch kept in
  `stage-reports/artifacts/v354/`. Chosen direction: LOCAL where its readers work, the described reader where LOCAL refuses or
  has no anchor, AI observations into the local path only with an independent witness from the drawing. NEXT: unblock a live
  B measurement on ARCHON/FRESH (key + reconciled ledger); a fresh sample for any next variant (FRESH is now seen); ridge
  direction (5 models, 4 publishers) and base-storey choice; metric + outline outside ARCHON measured together. Private
  package `BuildPlan-V354-Private.zip` (outside Git, 124 694 220 B, sha256
  `3e9d097be2dfda77ce6ebd810901019a568cd2cc9b649e402d8a6ed107c352d6`, 1610 files, MANIFEST checked after unzip).
- **Previous brief (v3.53.x, superseded by v3.54 on 2026-11-15):** OWNER v3.53.0 (2026-11-10), continuation v3.53.1, coordinator update v3.53.2 (2026-11-11): a
  working analyzer in the app and a correct whole exterior, without new hosting, a raised 5 USD limit, the disclosed
  key, H2/the private benchmark or ForgeShape changes. Campaign on `claude/new-session-3kzcgh`, `[skip ci]`, no
  merge/PR. Checkpoint code: `80a866e` (matrix on `b1159af`). Latest stage: v3.53.14 (independent scale evidence and outline boundaries — diagnosis, NO code change and no new APK: Supertunie 2 E fails on the outline, not the scale — with a manually confirmed metric (diagnostic) the refusal is the same PLAN_NO_WALLED_ENVELOPE (the glazed top facade gives no wall band, the right side wall merges with the terrace screen), and even with a hand-set envelope the layout is refused at 66.4/93.56 m², so admitting the 690 reading would not change the scene and the outline slice is deferred with that cause; the v3.53.9 wide-glazing closure has no case there (no wall piece on the facade line); Calandivy: the copy 1339 improved is the room-area copy, the scene is unchanged; Nolany 2 garage −0.5 m is a decomposition decision (the right garage wall strip is left outside), not dimension assignment, left for later; the 8 metric-evidence records lost in 1339 rebuilt on both codes with full hashes (byte-identical to the two surviving originals); APK 1339 stays current; corpus 67/80, 13 refusals, room table 99/169 unchanged; report `stage-reports/SOURCE_TO_MODEL_V35314.md`). Latest code stage: v3.53.13 (dimension binding and scale resolution — an ink is not neutralised by a page vote solved from the ink itself; a label a hidden tick under a cover would make a part's number stays a candidate; a STRONG metric scale is not traded for a rival with under half its independent support — metric solver 1.8.0, dimension topology 1.6.0 (cover provenance only), plan resolver 1.6.0, solver 2.43.0, code `5240d7e`, contract `459cc2d`, APK 1339; regression on the same bytes: 162 houses, lines 0 changes, metric evidence 134/161 identical, production 22/27 changed houses identical, 0 new refusals, Nolany 2 refusal → model, Torenie 3 at its measured scale; corpus 67/80 models, 13 refusals; room table 99/169; the wide-mark placement variant was rejected (6 879 marks moved in 161 houses); report `stage-reports/SOURCE_TO_MODEL_V35313.md`). Before it: v3.53.12 (a dimension line hidden over long stretches by drawings laid over it is one line when it ends in a tick at both ends — dimension topology 1.5.0, solver 2.42.0, service 1.11.0, APK 1338; report `stage-reports/SOURCE_TO_MODEL_V35312.md`). Before it: v3.53.11 (the frame a fully read overall dimension states where the wall witness runs on past it — logo and driveway ink beyond the line is no building; solver 2.42.0, service 1.11.0, APK 1337; report `stage-reports/SOURCE_TO_MODEL_V35311.md`). Before it: v3.53.10 (plan extent at the wall face; solver 2.41.0, APK 1336; `SOURCE_TO_MODEL_V35310.md`), v3.53.9 (outline at wide glazings and gates; solver 2.40.0, APK 1335; `SOURCE_TO_MODEL_V3539.md`), v3.53.8 (closed parts of the house recovered, partitions under their own roofs, measurement apart from the run; solver 2.39.0, APK 1334; `SOURCE_TO_MODEL_V3538.md`), v3.53.7 (audit, no code change; `SOURCE_TO_MODEL_V3537_AUDIT.md`) and v3.53.6 (OWNER brief of 2026-11-12, rooms and
  outline), code `9824e17`, report `stage-reports/SOURCE_TO_MODEL_V3536.md`. Earlier: `SOURCE_TO_MODEL_V3535.md` …
  `SOURCE_TO_MODEL_V353.md`.
- **Rules:** `CLAUDE.md`, `AGENT_PROTOCOL.md`, `APP_SPEC.md`, `docs/ANALYZER_CONTRACT.md` (§6.1), `docs/ANALYZER_API.md`
  (the house reader as a private pilot; PowerShell instructions for the owner's key).
- **What exists:** the described path (a vision reader describes the whole house once in a closed vocabulary; a
  deterministic check and builder 0.7.0; the existing emitter, validator, compiler), behind spend books with a
  cumulative ceiling and a pilot token. Held-back control S53-E3: a model on 6/6, a recognisable candidate by the
  frozen narrow rule on 5/6 — not the OWNER's acceptance; scored record unchanged.
- **v3.53.2, done without a paid call:** anchors carry scope and premise (a verified scale does not make an outline
  complete; whole vs local measure; counter-case and real-plan consumer tested); the Android client sends a run-time
  pilot token on the submission only, shows the reading phase and hash-verified pictures, names a wrong token, heads a
  described result as limited, cancels — tested on the JVM against responses captured from the real server with a
  stand-in reader; the builder cuts corner and in-face recesses (`PocketV2`) and places rooflights on hip end planes
  and cross gables (ten recorded descriptions: 8 byte-identical, rooflights 9/13 → 13/13, canopies 13/15 → 14/15,
  audit findings 5 → 5); the SDK trial saves model/program/scene/diagnostics, exits 2 on no model, continues one set
  of books from the campaign ledger and checks byte determinism.
- **APK 1328** (same signature `6e48fac4…`) is a REPLAY/CONTRACT test build: no service with a reader exists, so the
  token field and reading panel only matter against a service the OWNER runs. Android UI NOT_VERIFIED.
- **LOCAL analysis on Android (2026-11-11):** APK 1324..1328 stopped at once (RUNTIME_STOPPED, no hello): resvg-wasm
  makes a strict `TextDecoder` at load, which Node 18 without ICU refuses (ERR_NO_ICU), and the failed import ended the
  `:analyzer` process. Fixed in `f8cbb1c` (strict UTF-8 decoder adapter, launcher exits 4 instead); **APK 1329**, same
  signature. Verified off-device (bundle from the APK, Node 18.20.4 + no-ICU simulation, live Bakopy page → hello,
  done, scene loads); NOT run in the app: no emulator here (no KVM), no device. Report
  `stage-reports/LOCAL_ANALYZER_1328_CHECK.md`.
- **v3.53.3 (2026-11-11), LOCAL geometry:** Bakopy's roof on 1329 matches its sources (the attached-gable ridge fault
  is the described path's only). The family fixed: a room the box reading walked into through its own balcony door,
  which cut a one-rectangle house into a body and a flat-roofed annexe beside a lost corner. Now a printed opening
  callout agrees with a gap that jamb ink narrowed, a part the house has only a door into is a room when it has a
  STRONG opening of its own, and the plan is read a second time with that opening shut (`rereadEnclosedRooms`; taken
  only if it builds the room and loses nothing). Solver 2.35.0, boundary evidence 1.3.0, code `d090cf1` + `c5849fd`.
  Corpus (33, same sealed inputs): 31 identical, Skalnice (DEV) one body 16.00 × 9.90 m under one gable as its
  sources say, Willa Julia 17 NO_MODEL → MODEL. Independent trial, 9 new public houses from the URL: 8 models, 1
  refusal, all 9 identical before/after — the fix disturbs nothing and its cause was not met again. **APK 1330**
  (same signature): signature, version and manifest 12/12 verified; bundle from the APK under Node 18.20.4 + no-ICU,
  live pages: Bakopy scene byte-identical to 1329's, Skalnice to a saved scene. Android UI NOT_VERIFIED (no emulator,
  no device). Report `stage-reports/SOURCE_TO_MODEL_V3533.md`.
- **v3.53.4 (2026-11-11), LOCAL roofs:** what one roof covers is read apart from where the walls divide the plan.
  A single-storey plan's closed eaves line (`eave-outline.ts`: thin dashed lines an eaves' distance outside the walls)
  cuts its bodies — the largest rectangle under it the main body, what it encloses past that a wing under the same
  roof, an unwalled end of a wing a porch on the post the plan draws, an unbuilt part in a face a recess; a wing
  carries the roof of the eaves' rectangle through the main body (hip planes meeting in valleys, or a valley-joined
  gable); a view down the main ridge showing one level top over the main body and a body each side of it is a roof
  crossing the main one (`readTopWithMain`), built as one roof; a stated hip yields only to every view reading a
  gable. Solver 2.36.0, code `35eef39` + `3ea0b18` (+ guard `3a8fe09`). DEV 3/3 match their sources in roof extent,
  number of roofs, ridge directions and joins (Litodory one hip over 15.5 × 12.0; Przebiśniegi 27 an L of two hips
  with valleys, living room built, porch open; Bakopy 5 a cross roof). Corpus 33/33 identical on sealed inputs; the
  1330 independent nine: 5 identical, 4 changed as the sources say (the three DEV, Kruszczyki 14 hip for gable).
  Fresh trial frozen before judging: ten new-family houses 10/10 identical (the rule changed none — kept); extension
  of eight single-storey houses: 7 identical, Lipienniki 6 changed as its source says after a lost-entrance regression
  found there was fixed. **APK 1331** (same signature): signature, version, manifest 12/12 verified; bundle from the
  APK under Node 18.20.4 + no-ICU on three changed houses, hello to a saved and loaded scene, models equal to the
  replays. Android UI NOT_VERIFIED (no emulator, no device). Report `stage-reports/SOURCE_TO_MODEL_V3534.md`.
- **Blocked, exactly:** one paid reading through the SDK adapter needs the OWNER's key in their own terminal (this
  session cannot hold it; its secret form refuses the provider's host). Dry run: 401, exit 2, nothing booked. No host;
  a proposal (VM price only, disk separate, no reliance on a waiver) is in `docs/ANALYZER_API.md`.
- **Spend:** unchanged, 2.72807938 of the cumulative 5 USD since E12 (92 entries, CLI token estimates, billing
  UNCONFIRMED). The provider's own stop is a workspace's monthly limit; the campaign's cumulative limit is the books'.
- **Still wrong in houses, named:** a part of the house under the common roof built flat where a body with a roof
  of its own stands outside the eaves line, or the house has more than one storey (LOCAL; V3534 §12); opening heights
  where an elevation does not register (chimney above the ridge) or a callout is misread; eaves built 0.6 m where
  plan and section say about 0.9;
  ridge of an attached gable on a square plan (described path); roof features the reader does not
  state; a balcony through an eave; two-tone facades; porch roofs as flat plates; recesses above the ground storey;
  rooms: parts of a house with no room polygon, rooms opened without a drawn swing merged with their neighbour, a
  body cut on its wall's inner face, room numbers mostly unread (V3536 §11).
- **Not measured:** the anchors on a real house with a live reader; anything on a device.
- **Verification baseline:** 15 historical vitest failures (listed in V3532 §7) and 4 Android JVM failures on the 005T
  bundled scenes (files unchanged since `5ad2dd5`).
- **v3.53.5 (2026-11-12), LOCAL roofs — a common roof beside a roof of its own:** the eaves line may outline PART of
  the house. First wrong decisions on the DEV sheet (Macierzanki 4 G2), each measured: a 7.6 m eaves line dropped as a
  hatch for clutter beside it; a pergola rafter taken for the eaves; the eaves drawn through the lower garage block
  dropped as "inside a body"; and only then the body outside the outline unreading it. Reader `eave-outline` 1.2.0:
  thickness against the run's own length, families of equal dashed lines are none of them eaves, an eaves line seen in
  the open is followed through a body, the footprint is taken in to faces that run along the side, and a body wholly
  beyond the roofed footprint keeps the walls' cut (`RoofExtent.beyond`; its own roof is for its own evidence). A line
  cut for a roof is not a wall: between bodies under one read roof too little wall drawn is no wall, and an undrawn
  stretch of a shared wall wider than two door leaves is open, not a door under a lintel. Solver 2.37.0, code
  `6ee8dee`. DEV after compile: Macierzanki one L-shaped hip over the main body and the wing with a valley, the garage
  block flat beside it, exterior openings 16 → 16, the double wall through two bedrooms gone. Cause test fails 10/16 on
  the 1331 code. Corpus 33/33 identical; the 27 houses of the 1331 trials: 23 identical, 4 changed as their sources say
  (Macierzanki; Przebiśniegi 27 and Bakopy 5 — a passage for a 3.7 m / 2.9 m "door" across a room; Lipienniki 18 E —
  refusal → one gable over 15 × 10). Fresh trial frozen before judging, 20 houses of 20 new families, both codes on
  the same sealed bytes: 19 identical, 1 improved (Bengali G2E: a wing recovered under the common hip, by the reader
  fix), 0 worse, 7 refusals unchanged; the partial-outline rule fired on one fresh house (Karmazyny 2 G2), read the
  bodies as the sheets show them, and left the scene identical — and wrong in roof shape, for two decisions downstream
  (main ridge axis; `UNDER_MAIN` before the eaves wing). Twelve sealed packages of five other publishers: identical,
  no eaves line found on any — stability only. **Scope stated in the report:** the scene-level recovery of a common
  roof BESIDE a separate roof is shown in DEV only and on one publisher's sheets. **APK 1332** (same signature):
  SHA-256 `92aaf06f…f45bee`, manifest 12/12; host runs from its bundle under Node 18.20.4 + no-ICU — see the report.
  Android UI NOT_VERIFIED (no emulator, no device). Report `stage-reports/SOURCE_TO_MODEL_V3535.md`.
- **v3.53.6 (2026-11-12), LOCAL rooms and outline — rooms are the storey's, not the roof bodies':** first wrong
  decision, measured on Macierzanki 4 G2: the interior was read under each roof body apart (`readInterior` per body,
  then a join), so a partition, a jamb or a room on the technical line between two bodies was lost and the fragments
  chained into one 104 m² region; the garage's 5.17 m "door" stood on a line the grid cut through one walled room.
  Now bodies with no wall drawn between them are one zone read once (`storey-zones.ts`, `readInterior` with `domain`);
  ink crossing a contact is no wall on it; a wall shared along part of a side moves the floor there only; two
  rectangles of one walled room are one body (`joinOpenSeams`); a corner recess under the roof is no room's floor;
  three door rules (between two corners, against the wall across, between jamb nibs) read a door only from a drawn
  swing (`swingArcInDoorway`: four fifths of the quarter arc a line darker than the sheet on both sides, a leaf beside
  it that closes the doorway, the doorway clear). Solver 2.38.0, code `9824e17`. Rooms identified by hand-set seed
  points, never by the analyzer's own number reading; declared area a check, no polygon scaled. DEV (four houses, 57
  ground-floor rooms): rooms matching sheet and list within ±10 % 27 → 43, none lost; Macierzanki rooms 7/8 = 12.84 /
  14.43 m² against 13.04 / 14.55 listed (the board's 14.1 / 15.7 are the printed clear spans' products), garage one
  35.35 m² room, no shared "door". Frozen trial (12 houses of 12 families, 169 rooms, both codes on the same sealed
  bytes): 72 → 87 rooms, 5 houses improved, 2 unchanged, 5 identical, 0 worse, 7 refusals unchanged. Regression, 80
  sealed runs: 18 identical, 44 changed, 18 refusals on both sides; indicative room match up 25, same 19, down 0; new
  compile errors 0; roofs changed only in Macierzanki (two garage roofs → one). **Scope stated in the report:** one
  publisher, ground floors; 82 of the trial's 169 rooms are still merged, missing or off, and in five trial houses
  no rule acted. A first version that moved every body cut on a wall's inner face onto the drawn face broke 40 pinned
  005Q wall-strip tests; the move is kept for seam-joined bodies only and the conflict is recorded (Muraje's rear wall
  stays 0.55 m inside its drawn face). Tests on the delivery tree: 2221, 13 failing, the same 13 names as the base.
  **APK 1333** (same signature): SHA-256 `8dcdf40c…1002f3`, manifest 12/12; host runs from its bundle under Node
  18.20.4 + no-ICU on three live pages, models equal to the replays, scenes saved and loaded. Android UI NOT_VERIFIED
  (no emulator, no device). Report `stage-reports/SOURCE_TO_MODEL_V3536.md`.
- **v3.53.7 (2026-11-12), audit of the LINK analyzer after APK 1333 — no production change, no APK:** base `9824e17`
  reproduced on a clean tree (three houses, model and program hashes equal to the delivery). Of 18 refusals in 80 runs,
  17 state the same shortfall against the published footprint and 9 have a full extent with the house's area in grid
  cells classed as outside — the pattern confirmed on the sheet for Azolle 7 (`plan-decomposition.ts:2495`); Nigelle 4
  and Torenie 3 lose their wings at the plan extent (wall-ink fallback taking in the publisher's logo; a tick hidden by
  it), and in Torenie the published-footprint arbiter then accepts a false scale (model 27.6 % too large). One of the 19
  MISSING rows is a reference-point artefact (18 real). The four WALL_NOT_UNDER_ROOF warnings are partitions standing
  up to 7.25 m above an attached flat roof — a visible scene regression of 1333. 005Q: lifting the restriction moves
  the face in 3 of 62 models, each supported by the sheet (chains and opening callouts), but in tests it overlaps a thin
  attached body (9 tests: outright refusal instead of the partial preview) and loses named platforms; the conditional
  variant frozen beforehand moves none of the three. Recommendation: keep N1a; a conditional face correction only as its
  own stage under five stated conditions. The Master Plan v3.53.6 is not in the repository or the environment. Report
  `stage-reports/SOURCE_TO_MODEL_V3537_AUDIT.md`.
- **v3.53.8 (2026-11-12), closed parts of the house recovered:** base `9824e17`. Azolle 7 (DEV): the front door
  between a wall end and a 0.9 m pier too short for a band left its cell edge open (`closureOf` sees only band pieces
  inside an edge), so the fill took the vestibule and kitchen for garden. A door between jambs read from the ink now
  shuts the edge for the fill only — one jamb a wall the band reader found, a callout of the door's width at it, and
  not both jambs walls turning in (a recess mouth stays open). With a near-tie tiling that prefers walled seams and a
  seam through one enclosed space read as OPEN (a ≤ 1.2 m lining strip behind which the wall stands does not count),
  Azolle covers 180.8 of 181.41 m², rooms 1, 13, 14 recovered (MISSING 4 → 0, garage +54.8 % → −2.2 %), compile errors
  4 → 1; still PARTIAL (pantry partition unread, day zone MERGED). The nine refusals have other causes (wide mouths,
  extent at an inner face) and stay refusals. A partition is cut wherever the roof over it changes (flat slab soffit,
  own cross gable, own plane roof): WALL_NOT_UNDER_ROOF 8 → 1 over 80 runs (Bratki, Dzwonki 3, Wasabi, Bakopy, Bakopy 5
  fixed; Pod Miłorzębem is a ring wall). The result carries `measurement` (run COMPLETED apart from coverage, scale and
  quantities, each limit with its consequence). 80 runs: 0 outcome changes, 0 room-match losses, 48 identical, 18
  refusals in both; frozen room table 87/169 → 87/169 (Azolle +3 OK, its day zone OPEN_OK → MERGED). Fresh trial of 10
  frozen houses: 9 identical, Sadzcach improved, Mekintoszach refused in both (scale). Biggest remaining: refusals where
  the wall envelope ends before the house (8 of 9 DEV refusals) and covered corners enclosed by the ring (3 fresh houses,
  as in 1333). APK 1334, same signature; Android UI NOT_VERIFIED. Report `stage-reports/SOURCE_TO_MODEL_V3538.md`.
- **v3.53.9 (2026-11-13), outline at wide glazings and gates:** base `f4a4221` (APK 1334). First wrong decision in
  the DEV refusals, on the sheets: the walled envelope (box of the long bands' axes) ends at an inner wall when a facade
  is piers and wide openings, and the bay rule took a side wall only as ONE band STARTING at the box's edge — a house
  wall running through the edge from inside, or broken at the edge by a glazing wider than a lintel, was not a side
  wall. Now a side wall is the chain of collinear bands of one wall line, joined across holes no wider than a lintel or
  across a hole the wide-gap reader already decided is an opening in that wall; what shuts the mouth is unchanged
  (both side walls reach the far line plus a drawn infill or a matching callout; the split hypothesis does not apply to
  chained bays). The chained reading is taken only when the outline (005C) adds nothing and it builds more; the gate
  rule keeps its tiling barriers. Only the flood/cell boundary changes — walls, windows, doors and gates are still
  emitted by `openings-v2`. Jaskrzyny (DEV) refusal → model 161.39/161.96 m² MATCHES, scale MEASURED, 0 compile errors,
  west window 3.30 m, gate 5.00 m; Malwina 44.4 → 121.0 m² (still refused: garage). 80 runs: 62 identical, 0 changed
  models, refusals 18 → 16 (Jaskrzyny, Anodach — Anodach with 3 existing OPENING_ABOVE_WALL_TOP errors in its rear
  wall); 10 fresh 1334 packages 9 identical + 1 refused in both; every control identical (Azolle, Bakopy, Gaurach
  portico, Kalandrynie recess, Tiliach/Kocimiętki/Przegorzany corners); frozen room table 12/12 identical. Fresh
  frozen trial (14 new families, expectations sealed before replay): 13 identical, Liredy NEAR → MATCHES (garage behind
  a 2.85 m gate, false 3.85 m window gone) — transfer shown for the gate case; glazing on a wing's side wall only on DEV.
  Ofelia 2, Stellarie (extent at the inner face), Lulo 3, Renklody 15 (scale), Layla 2 remain refusals. APK 1335,
  same signature; Android UI NOT_VERIFIED. Report `stage-reports/SOURCE_TO_MODEL_V3539.md`.
- **v3.53.10 (2026-11-13), plan extent at the wall face:** base `961fb1f` (APK 1335). First wrong decision in Stellarie
  and Skalnice 3 (DEV): the overall dimension line ends with a tick on an exterior wall's outer face, a witness line
  crosses it at the wall's inner face, and the 005I end-span rule trimmed the wall-thick unread last segment as a stub —
  the frame stopped on the inner face and the whole wall on that side fell out. Now kept (`KEPT_WALL_FACE`) on that
  side's own evidence only: the end tick on the outer face of a long wall band whose inner face lies inside the segment
  (no longer than its thickness plus half a wall), the band meeting a wall of the other orientation at a corner. Scale
  and built faces (005Q/N1a) untouched. Stellarie refusal → model 188.68/188.41 m² MATCHES, scale MEASURED, 0 compile
  errors — but its 5.14 m gate (dashed, callout unread) comes out as a 0.53 m-tall window, plus a merged 6.14 m north
  glazing and a spurious 3.48 m garage opening, while `measurement` says USABLE_IN_SCOPE; Skalnice 3 refusal → model
  168.37/167.15 m², scale UNVERIFIED (LIMITED). 104 runs (80 + 10 of 1334 + 14 of 1335): 102 byte-identical, corpus
  models 64/80 → 66/80 (both DEV), no other model changed, room table 87/169 unchanged. Fresh frozen trial (16 new
  families, pages 13–15, expectations sealed): 16/16 identical, no activation — transfer NOT shown, scope limited to the
  DEV family; Wrotycze (moved to DEV) loses both sides through an interior chain framing the axis — another mechanism.
  Nigelle 4: the publisher logo joins the wall witness and becomes two masses, the thin-walled left wing is a detached
  group; Torenie 3: 3.98 cm/px from a resolution hypothesis against the strong 3.128 (SCALE_DEPARTS, NOT_USABLE) — first
  losses recorded, no code change. APK 1336, same signature; Android UI NOT_VERIFIED. Report
  `stage-reports/SOURCE_TO_MODEL_V35310.md`.
- **v3.53.11 (2026-11-14), the whole outline against sheet graphics:** base `6a899f1` (APK 1336). Nigelle 4 (DEV): the
  wall witness took in the publisher's logo letters under the plan and the low driveway walls past the garage gate;
  against it the unread overall lines under the plan (474 + 926 = 1400) were judged interior, the frame came from the
  witness: the logo became two masses, a planter strip a third, the thin-walled west wing (living room 5, kitchen 3)
  fell out. Now, where the read frame rests on the wall geometry and a fully read overall chain (each segment read,
  beside the building, spanning ≥ 75 % of the witness) says the building ends before the witness, the ink beyond its
  ticks is cut from the witness, the other axis is judged against the cut witness (only when its exterior line is drawn
  beyond the stated end), and sides snap outward only, to a long wall's outer face (`statedFrameOverWitness`). Scale,
  005I, N1a untouched. Nigelle SHORT 175.35 → NEAR 237.58/255.91 m², scale MEASURED, 0 compile errors, west wing built,
  logo and planter masses gone, driveway and terraces open; room table for the house MISSING 8 → 0; remaining: garage
  −11 %, WC −37 %, room 9 −10.5 %, vestibule merged with the boiler room, assumed window heights. Wrotycze (the 1620 line
  is not detected as a chain) and Supertunie 2 (scale: 1350 read as 1150) are other mechanisms, not fixed. 120 runs
  (80 + 10 + 14 + 16): 119 byte-identical, corpus 66/80 models, 14 refusals (unchanged), room table 87/169 → 96/169;
  other publishers 18/18 and a fresh frozen trial (12 new families, pages 16–18, expectations sealed) 12/12 identical,
  no activation — transfer NOT shown. API trial (B original + questions, C + crop/mask) prepared and NOT measured: no
  secret, billing not agreed (ledger 2.72807938 USD / 5 unchanged); D unavailable. APK 1337, same signature; Android UI
  NOT_VERIFIED. Report `stage-reports/SOURCE_TO_MODEL_V35311.md`.
- **v3.53.12 (2026-11-14), dimension lines, meaning and scale:** base `681f6cf` (APK 1337). Wrotycze E (DEV, priority):
  the first loss was detection — the overall `1620` line, cut by two trees, broke into three runs none holding two
  ticks. Dimension topology 1.5.0 (`joinCoveredRuns`): collinear runs join when every gap is ≥ 80 % covered by ink,
  the facing ends are no marks, no piece holds more than one tick of its own, no gap exceeds ¼ of the span, and both
  ends of the joined line are TICK. Wrotycze: refusal → model 150.11/159.28 m² (MATCHES), scale MEASURED 2.409 from two
  independent readings on two axes (independent anchor `980`: 2.411), outline on the exterior faces, 0 compile errors,
  20 openings, `PARTIAL_3D_PREVIEW`/`LIMITED`; room 12's north strip (≈ 5 m²) stays open. Supertunie 2 E (lattice
  misreads 1350→1150 and 690→640, `SCALE_RANKED` selection, a label `TEXT_INK` mark splitting the 690 chain) and
  Torenie 3 (3.9815 vs 3.128 cm/px, still SCALE_DEPARTS/NOT_USABLE) are other mechanisms — traced, unchanged, not
  worse; research variant S (external reading leads over a SUPPORTED lattice) kept separate, same refusal. Same bytes,
  both revisions: line screen on 150 houses (57 with lines added, 1 replaced, none lost), full production on the 69
  with any change: 68 identical, 1 change (Wrotycze), 0 new refusals or errors; corpus 66/80 and room table 96/169
  unchanged. Fresh frozen trial (12 new families): lines added in 6, activation in the model 0 — transfer NOT shown,
  12/12 stable. Named risk: a tick wholly hidden under a drawing joins a segment row into one overall line (Stellarie;
  the bound `1010` was refused by the sheet scale, no effect) — a binding guard belongs to the next stage. API: no paid
  call (no secret, billing not agreed), B/C unmeasured, ledger unchanged. Matrix: no red test from the change (13 known
  + 5 environmental, each re-run). APK 1338, same signature, bundle 12/12; LOCAL from its bundle: Wrotycze
  `3ca6e769ee60`, Gaury 5 `d4817e71600c` (= 1337). Android UI NOT_VERIFIED.
- **NEXT (one action):** the OWNER installs APK 1338 and runs LOCAL on the Wrotycze E link (a model instead of the
  refusal; known: room 12's north strip open, interior partly read). Next code candidates, by measured size: reading
  and scale arbitration when the lattice misreads (Supertunie 2: reader, ensemble policy, the label mark that splits a
  chain) and Torenie 3's scale arbitration — one stage with its own regression, carrying the binding guard for lines
  joined across cover; lowest storey under-covered in fresh-trial refusals; openings on recovered walls. Still open:
  005Q — keep N1a, or the conditional face correction as its own stage.
- **(superseded by v3.53.12) NEXT:** the OWNER installs APK 1337 and runs LOCAL on the Nigelle 4 link (the whole house with the west
  wing, no logo masses; known: garage and WC areas, vestibule merged). For the API trial the OWNER decides on billing and
  enters the key in the secure form or runs the one host command (README in `research/source-to-model/s5311/
  evidence-questions/`). Next code candidates, by measured size: overall line not detected / interior chain frames the
  axis (Wrotycze); scale read against an independent metric (Supertunie 2, Torenie 3, Nad Rzeczką 2); lowest storey
  2–59 % covered in four fresh-trial refusals (not yet diagnosed); openings on recovered walls (Stellarie) and an opening
  defect reaching `measurement`. Still open: 005Q — keep N1a, or the conditional face correction as its own stage.
- **(superseded by v3.53.11) NEXT:** the OWNER installs APK 1336 and runs LOCAL on the Stellarie link (the whole house with the east
  wing and the garage; the gate is still a wrong window — known). Next code candidates, by measured size: the frame from
  an interior chain or the wall witness (Wrotycze, Nigelle 4 with the logo, Supertunie 2; 9/16 refusals in the fresh
  trial); the scale chosen by a hypothesis against a strong metric (Torenie 3); openings on recovered walls (Stellarie
  gate/glazing, Malwina garage) and an opening defect reaching `measurement`; Anodach's rear-wall height. Still open:
  005Q — keep N1a, or the conditional face correction as its own stage.
- **(superseded by v3.53.10) NEXT:** the OWNER installs APK 1335 and runs LOCAL on the Jaskrzyny link (the whole house with the
  garage, west window 3.30 m, gate 5.00 m, "Pomiar" MATCHES). Next code candidates, by measured size: extent at an
  inner face (Stellarie, Skalnice family); a garage refused by the walled-perimeter rule when its callouts are
  unreadable (Malwina); wide mouths with no infill and no read callout (Ofelia 2, Layla 2, Lulo 3); covered corners
  enclosed by the ring; Anodach's rear-wall height under the flat roof. Still open from v3.53.7: 005Q — keep N1a, or
  the conditional face correction as its own stage.
- **(superseded by v3.53.9) NEXT:** the OWNER installs APK 1334 and runs LOCAL on the Azolle 7 link (the whole house, garage door
  2.75 m, the "Pomiar" section). Next code candidates, by measured size: the wall envelope that ends before the house
  (wide mouths, extent at an inner face — 18/80 refusals); covered corners enclosed by the ring; unread pantry/wardrobe
  partitions. Still open from v3.53.7: 005Q — keep N1a, or the conditional face correction as its own stage.
- **(superseded by v3.53.8) NEXT:** the OWNER decides, on the v3.53.7 audit (§c, §d): 005Q — keep N1a, or order the conditional
  face correction as its own stage; and the next production slice — recommended: outline completeness (a grid cell the
  outside flood reaches is not discarded whole), with the partition-above-the-roof regression fixed alongside. Still
  open from 1333: the OWNER installs APK 1333 and runs LOCAL on the Macierzanki 4 G2 link (bedrooms 7 and 8 as
  two rooms, the garage one room without an inner wall; provenance "solver 2.38.0"). Next code candidates, by measured
  size: bodies and floors that are not built at all (19 trial rooms have no polygon); the body cut on a drawn wall's
  inner face (needs the OWNER's word on 005Q's "name it, do not move it"); rooms opened without a swing (sliding
  doors, wardrobes, pantries). Multi-storey roof extent (Telimy 4, Karmazyny 2 G2) stays open, unchanged by this stage.
- **Decision register:** D53-1 a description is a candidate for recognition, never a measurement. D53-2 paid requests
  only on a host, on the host's key. D53-3 an invalid optional item is dropped and named. D53-4 only uniform rescaling.
  D53.1-1 spend is a reservation under a cumulative ceiling; what is not known to be free is counted; never a reset.
  D53.1-2 the paid path needs the pilot's token; no anonymous paid path, the older vision flag included.
  D53.1-3 an anchor says the size is right, not the architecture: the reader is asked after a weak drawings model and
  builds on the drawings' measures; a complete anchored model is the answer and is free.
  D53.1-4 a canopy stated inside a body is a recess (walls stand back under the roof), a projection (under a metre) or
  named and not built — never a plate through walls.
  D53.2-1 a measure is a measure OF something: a whole-house anchor needs overall dimension lines or a complete
  outline; a local measure constrains its body only; partial models are not banned as anchor sources.
  D53.2-2 the app may send one credential, typed by a person at run time, on the submission only; never a provider
  key or a build-time credential.
  D53.2-3 a deep porch inside a body over part of a face or at a corner is the model's pocket on the ground storey,
  under what the body carries; refused forms are named, never a plate through walls.
  D53.2-4 a trial has one set of books that opens at the campaign ledger and never below it; a paid reading without a
  model is a failure exit.
- **CAMPAIGN:** WORK_IN_PROGRESS. **Android UI:** NOT_VERIFIED.

## Completed stages

| stage | branch | final commit | result |
| --- | --- | --- | --- |
| STAGE BUILDAPP-00 — BUILDWORLD / SEMANTIC BUILDING EDITOR / BUILDING DSL | `claude/buildapp-buildworld-v1-7y6yqh` | `da01f5d328fc2d4f54aabb6b8fff669508d2d805` | PASS |
| STAGE BUILDAPP-00A — WALL TOPOLOGY / JUNCTIONS / ANALYZER-FRIENDLY WALL RINGS | `claude/buildapp-buildworld-v1-7y6yqh` (same harness-designated branch; no suffix was forced beyond the one recorded in BUILDAPP-00) | implementation `50a46370994e3cad7180857a19b87a9f9979d43f`; docs `a8ac902cc4e74f2102adb5b9e1b56bc341a04cf1`; the final HEAD is the one commit above the docs commit that records these SHAs (see `stage-reports/STAGE_BUILDAPP_00A.md` and `git log`) | PASS |
| STAGE BUILDAPP-01 — MARCÓWKI REFERENCE MODEL THROUGH THE REAL BUILDING DSL | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `0df518186bb61b8a365cd9fc11d68ad875be88ca`; implementation `7a6d6168d44f2c75eb0a6bd0974ed1cda72e4478`; docs: the commit that carries `stage-reports/STAGE_BUILDAPP_01.md` and this row | PASS |
| STAGE BUILDAPP-01A — MARCÓWKI ARCHITECTURAL FIDELITY CLOSURE | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `d40fa39733c80bf0b1e35c2233c8ea8ba0c542b7`; implementation `2de2f26328ec45ad99b47da0d9d956e8bc4d4cf9`; docs: the commit that carries `stage-reports/STAGE_BUILDAPP_01A.md` and this row (the final HEAD, see `git log`) | PASS |
| STAGE BUILDAPP-01M — ANDROID BUILDWORLD MODEL PREVIEW APK | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `2949580af66f4d7ec848793a9469763afc4209f5`; implementation and docs: the commit that carries `stage-reports/STAGE_BUILDAPP_01M.md` and this row | PASS |
| STAGE BUILDAPP-02 — SOURCEPACKAGE + VISUAL SOURCE OBSERVATION GRAPH | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `dc6407e95f308fedfef064f09582ffa4df230810`; implementation `2b92d1f`; docs `ced70f0` | PASS |
| STAGE BUILDAPP-03 — PRIMITIVE RECONSTRUCTION + METRIC SOLVER | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `ced70f0dba7d32caa32ef726a5118643796a80fe`; implementation `361e466`, `5ab618b`, `fad9f39`, `8524a89`; docs `c1a9872` and the commit that carries this row (the final HEAD, see `git log`) | PASS |
| STAGE BUILDAPP-03M-FIX — ANDROID AUTO CANDIDATE RENDERING | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `f3766237840514fc60178ca6c9bf4f3c9e13ebbd`; CI micro-task `781d6d6`, `13108e5`; implementation and docs: the commit that carries `stage-reports/STAGE_BUILDAPP_03M_FIX.md` and this row | PASS |
| STAGE BUILDAPP-03R1 — IMAGE METROLOGY + PROPORTIONAL FACADE FITTING | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `4505e148cf03197b899d49c5335ed893e013ab1d`; implementation `c4c8816`, `ed83d0d`, `c315a35`, `0ec3291`, `067fd41`, `3ee3277`; docs: the commit that carries `stage-reports/STAGE_BUILDAPP_03R1_IMAGE_METROLOGY.md` and this row | PASS |
| STAGE BUILDAPP-03X — ANALYZER REFOUNDATION AUDIT + MARCÓWKI AUTO V2 | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `d5d6375d8675143730307d71f45c0d940fcd134b`; research `9363d6b`; audit and v2 schemas `13896a1`; pipeline `59d5676`; callouts, gates, apps and CI `7e01828`; fixtures, ridge axis and docs `606c829`; test runner `9f67eb9` (CI run 36057369183 green); docs: the commit that carries this row (the final HEAD, see `git log`) | PASS (owner review is the final gate) |
| STAGE BUILDAPP-03Y — EXTERIOR CLOSURE AND SEMANTIC STYLING | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `31dced4a42a92ad18f446d8dfe870e0c59b95a98`; implementation `1a9f514`, `ba71193`, `1437954`, `74d4646`, `603eb2e` (CI run 36240702093 green; APK artifact 10905870947, versionCode 1029); docs `9de7979` | **PASS — owner-accepted** (Auto v3 reviewed and accepted on the owner's phone) |
| STAGE BUILDAPP-03Y1 — IN-APP LINK ANALYZER + STABLE MOBILE CAMERA | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `9de7979c78468e91ce2ba29438258b527de5ffac`; implementation `aaa7f69`, `a1e1b13`, `950d401`, `7d9c85f`; docs: the commit that carries this row (see `stage-reports/STAGE_BUILDAPP_03Y1_IN_APP_ANALYZER_AND_GESTURES.md`) | **INFRASTRUCTURE BUILT — backend not mandatory** — all code, tests and CI green (run 36248477257; APK artifact 10908651204, versionCode 1034). The analyzer API is built but not deployed (no hosting credential). Since 03Y2 the phone analyses a link itself, so the service is an optional fallback, not a gate. Recorded at 03Y1: `BLOCKED_STAGE_BUILDAPP_03Y1_ANALYZER_SERVICE_NOT_DEPLOYED` |
| STAGE BUILDAPP-03Y2 — EMBEDDED LOCAL ANALYZER RUNTIME PROOF | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `743bb26dfec85658f643ac71797153832ebd20da`; implementation `ec25e4f`, `1b3e17e`, `55c50cc`; docs: the commit that carries this row (see `stage-reports/STAGE_BUILDAPP_03Y2_EMBEDDED_LOCAL_ANALYZER.md`) | **PASS — proof succeeded; Marcówki confirmed on the owner's phone.** The production analyzer runs inside the APK (nodejs-mobile 18.20.4). On an Android 14 x86_64 emulator in CI it analysed the live Marcówki URL (215.5 s and 142.1 s, peak 1 788 / 1 791 MiB, model `4a8e8ddc…` = desktop) and matched every desktop hash on the fixture. arm64 APK 29 911 875 B (+18 000 437 B). The owner then ran Marcówki locally on the arm64 phone. Recorded at 03Y2: `LOCAL_ANALYZER_PROOF_PARTIAL` (the phone had not been run yet) |
| STAGE BUILDAPP-03Y2G — GENERIC PLAN DECOMPOSITION + FAILURE DIAGNOSTICS + RARYTASY GENERALIZATION GATE | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `87c05889ade457fc3e6c5055ccff4589bff5c1e5`; implementation `a69af63`, `55f2c1c`, `7cfc534`, `4bc8178`, and the CI/docs commits after them; report `stage-reports/STAGE_BUILDAPP_03Y2G_GENERIC_PLAN_GENERALIZATION.md` | **CURRENT GATE**: **PARTIAL_STAGE_BUILDAPP_03Y2G_OWNER_PHONE_RECHECK_PENDING**. CI run 45 is green on all 10 jobs. The second house completes with one model (`b1d6d7b7…`) on desktop, on a fresh CI runner, on the APK's bundle on Node 18 without ICU, and on the Android 14 emulator (186.1 s, 2 096 MiB); Marcówki is unchanged; the direct APK asset is published; the owner's arm64 phone recheck decides PASS. |
| STAGE BUILDAPP-03G — ARCHITECTURAL PRIMITIVES AND ASSEMBLIES | `claude/buildapp-buildworld-v1-7y6yqh` | starting HEAD `4d171bd6f85ce172a13bfbe36fff447ffda10c22`; implementation `dd3c72a`, `40b9837`, `2294d5b`; report `281326a` (CI run 49 green on all 11 jobs, `architectural-assemblies` artifact 10921625262); this row's CI note: the commit after it | **PASS_STAGE_BUILDAPP_03G_ARCHITECTURAL_PRIMITIVES_AND_ASSEMBLIES** — schema 1.6.0: primitives, assemblies, typed relationships, UNKNOWN assemblies, capability registry, hypothesis pipeline (synthetic evidence only). 17/17 diversity fixtures and 8/8 pipeline demonstrations pass; Marcówki and the second house build the same buildings (hash changes schema-only, proven byte for byte). Not a claim of automatic recognition: the analyzer emits no 1.6.0 assembly yet. **03Y2G stays the open gate** (owner phone recheck) |
| STAGE BUILDPLAN-INTEGRATION-003A — UNIFIED PRESENTATION FOUNDATION | `integration/unified-buildplan-presentation-v1` (new branch from `claude/buildapp-buildworld-v1-7y6yqh` @ `c399a299a9a5034eb0242e51292eb3f7326fb17b`; donor BuildPlan-PC-Legacy `main` @ `b0e79675c7ebeacf718cd1392f62272fb400418b`, read only) | the commits listed in `stage-reports/STAGE_BUILDPLAN_INTEGRATION_003A_UNIFIED_PRESENTATION_FOUNDATION.md` | **PASS_BUILDPLAN_INTEGRATION_003A_UNIFIED_PRESENTATION_FOUNDATION** — the Android viewer shows the same BuildApp bundle in MODEL (unchanged), CLAY and LINE, with feature edges, a presentation-only roof covering and non-shadowing glass adapted from the donor viewer; model, compiler, mobile-scene and analyzer untouched, bundles byte-identical. Not seen on a GPU here (no GPU, no KVM): **owner phone visual check pending**; no owner acceptance is claimed. Not merged into the source branch |
| STAGE BUILDPLAN-INTEGRATION-003B — PRODUCT SHELL + RARYTASY FIDELITY | `integration/product-shell-rarytasy-v1` (from `integration/unified-buildplan-presentation-v1` @ `fb415e4`) | `8e8deb8`, `03922eb`, `76b6bde`, `a8d321e`, `17b58f4`, report `d2395b8`, owner APK CI `2d8ee75` (CI runs 53–55 green; owner APK run 55) | Product shell (Dom, 3D, Etapy, Koszty, Dokumenty) and the Rarytasy gabled garage (solver 2.1.0; Marcówki model hash unchanged). **Owner phone review: 3D showed a flat colour instead of the house** → fixed in 003C. Rarytasy stays PARTIAL (pergola, entrance canopy, second chimney) |
| STAGE BUILDPLAN-INTEGRATION-003C — IMMERSIVE WORKSPACE + CONSTRUCTION PROGRESS + 3D HOTFIX | `integration/immersive-progress-v1` (from `integration/product-shell-rarytasy-v1` @ `2d8ee75`; resumed at `30135c6`; donor Legacy `main` @ `b0e7967`, read only) | P0 fix `6e1dcf8`; progress `b247752`, `97541fe`, `4bf3757`; workspace `80b9887`; UI gate `70e4385`; Cycle 1 `de48ed7`, `cd60077`, `507d5c7`; Cycle 2 `83bb3dc`, `8f645b0`, `941cdb9`, `b25ccae`, `0ad5ef3`; Cycle 3 `af49ee7`; finish `89c8ad6`, `1169321`, `40cf940`; final build `6f9da1b` (CI run 73, green on every job); report: the commit that carries this row | **PASS_BUILDPLAN_INTEGRATION_003C_IMMERSIVE_PROGRESS_VERTICAL_SLICE_READY_FOR_OWNER** — the immersive product workspace ("The Folding Rule": Dom with the inked house and one figure, model-first 3D with the construction timeline / time machine, functional Etapy, honest Koszty / Dokumenty, Polish analyzer entry with "Model gotowy z ograniczeniami") built with Impeccable and taken through three audit → fix → verify cycles (critique 21 → 26/40; audit.native 13 → 15/20) and the finish review; no P0 / P1 left. Device gate on every run: the owner's journey at font 1.0 and 1.3, landscape, lifecycle / unhappy paths / collisions, and Marcówki + Rarytasy analysed through the app (model hashes unchanged; Rarytasy PARTIAL). OWNER APK versionCode 1073 (run 73, `6f9da1b`). Owner visual review pending |
| STAGE BUILDPLAN-INTEGRATION-004A — HOUSE-FIRST WORKSPACE + ADAPTIVE ANALYZER + KOSAĆCE TOPOLOGY | `integration/house-first-adaptive-analyzer-v1` (from `integration/immersive-progress-v1` @ `d199a0e`; donor Legacy `main` @ `b0e7967`, read only) | source `48034bc`, `e4e191d`, `a160561`; reconstruction `c3d47ff`, `b3dced2`; UI `7213834`; gates `b62a096`, `c42437e`, `43f052b`; cycles `fa31064`, `a9cca3e`, `93a72b6`, `0feddb4`, `1b80ba8`; device gates `f6b8a92`; report `1be45a7`, `54f0c1a`, `c3261a1`, `a14427c` and the commit that carries this row; final build `f6b8a92` (CI run 80, `workflow_dispatch` with the OWNER APK) | Three verdicts, recorded separately (§ "Where the house-first product stands"): **HOUSE-FIRST PRODUCT: TECHNICAL_PASS / OWNER_VISUAL_ACCEPTANCE_PENDING**; **ADAPTIVE SOURCE: PASS (router, generic reader, security) — the alternate Marcówki page is read and refused at reconstruction on evidence (PARTIAL for that one page, as the brief allows)**; **KOSAĆCE: PASS**. The house is the root (the 3D house full screen, one contextual sheet at a time, the analyzer as a task returning to the same house and camera, Koszty a named boundary); an unknown publisher is inspected, never rejected by hostname, and refused only with a typed reason; Kosaćce reconstructs without special-casing through the generic wall topology planner (`WALLS_OVERLAP` unchanged, Marcówki and Rarytasy byte-identical). Three Impeccable audit cycles closed every P1/P2; the OWNER checklist is in the report §AB. The terminal line is in the report |

| STAGE BUILDPLAN-ANALYZER-005A — GENERALIZATION COUNCIL + MULTI-HYPOTHESIS RESOLVER + TRUE PROGRESS TELEMETRY | `analyzer/generalization-council-v1` (from `integration/house-first-adaptive-analyzer-v1` @ `7cd8e0c`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | Council `ccdbd36`, `09fe527`; source `dbfe607`; resolver `f845d21`, `a3723ec`, `f1901e9`, `daf8b8c`; progress `69b0f93`, `5671e6f`, `5dbd0fb`, `968344a`, `a815ce5`, `1094d7c`; warnings `5c3fd22`, `dd664b6`; gates `18adefa`, `f466a64`, `f773a32`, `bdd7cb0`, `b7d7198`, `a3ace7a`; holdout `2bd2593`, `c77e5a8`, `883cb46`; post-Council `616c96e`; performance `56ca1e3` = **PRE_HOLDOUT_SHA** (CI run 96 green); holdout evidence `70636bc`; report `226f9ce` = final build (CI runs 97 and 98 green; run 98 is the `workflow_dispatch` with the OWNER APK, versionCode 1098); the APK record: the commit after it | Five verdicts, recorded separately (§ "Where the analyzer's generalization stands"): **ANALYZER GENERALIZATION ARCHITECTURE: PARTIAL**; **OWNER DEVELOPMENT CASES: PARTIAL**; **TRUE PROGRESS TELEMETRY: PASS**; **BLIND ARCHON HOLDOUT 1 (`dom-w-jablonkach`): ALGORITHMIC_FAIL**; **BLIND ARCHON HOLDOUT 2 (`willa-miranda`): ALGORITHMIC_FAIL**. Both blind houses stop on adequate drawings, on one shared defect below the resolver: rotated overall-dimension labels read upside down, which a circular chain correction or an interior extent turns into the wrong house. Not patched; next-stage input. The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005B — DIMENSION EVIDENCE REFOUNDATION + SCALE/EXTENT DECOUPLING + BLIND HOLDOUT ROUND 2 | `analyzer/dimension-evidence-refoundation-v1` (from `analyzer/generalization-council-v1` @ `bdacd42`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | reviews `c105add`; orientation `8d1204f`; scale `5896eb8`; extent `6401087`; resolver 1.3.0 `5f88060`; warnings/phone `bdbf033`; tests `daab627`; CI `9c9bfc1`; holdout protocol `8da1ee7`; acquisition router `598c1f0`; post-review `625b149`, `4a58bce`, `f57b2ad`; `27274ab` = **PRE_HOLDOUT_2_SHA** (CI run 101 green); holdout evidence `fb5b4af`; report `2e5a5bb` = final build (CI run 104 green, the `workflow_dispatch` with the OWNER APK, versionCode 1104; runs 102–103 superseded by the concurrency group); the APK record: the commit after it | Six verdicts (§ "Where metric truth stands"): **DIMENSION ORIENTATION: PASS**; **SCALE EVIDENCE INDEPENDENCE: PASS**; **PLAN EXTENT CLASSIFICATION: PARTIAL**; **OWNER DEVELOPMENT SET: PARTIAL**; **PROGRESS TELEMETRY: PASS**; **BLIND HOLDOUT ROUND 2: `dom-w-zurawkach` ALGORITHMIC_FAIL, `dom-w-modrzykach` ALGORITHMIC_FAIL** — both with the scale and printed extent right, both failing at the walled outline on a side of openings (willa-miranda's class). Not patched; next-stage input. The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005C — OPENING-AWARE EXTERIOR ENVELOPE + BODY RELATIONS + CROSS-PUBLISHER PROBE | `analyzer/opening-aware-envelope-v1` (from `analyzer/dimension-evidence-refoundation-v1` @ `d3235bf`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | baseline `3e76894`; round-3 protocol `e6220a9`, `cfa8640`; reviews `eef7133`, `2d45254`; boundary `7f3f557`, `a1913fc`; bodies `f62cd56`, `dfbec9f`; tests `1f26636`; source `432dbd2`, `b70aa41`, `64f7ff6`; Android `26b63e3`; matrix `1b330d3`; post-review `55a9c65`, `b0013ed`, `ca97516`; `e328121` = **PRE_HOLDOUT_3_SHA** (CI run 116 green, the UI gate on its re-run); holdout evidence and report `b3ad427` = final build (CI run 118 green, the `workflow_dispatch` with the OWNER APK, versionCode 1118; run 117 superseded by the concurrency group); the APK record: the commit after it | Seven verdicts (§ "Where the opening-aware envelope stands"): **OPENING-AWARE EXTERIOR ENVELOPE: PASS**; **ATTACHED BODY / BAY RECONSTRUCTION: PARTIAL**; **CROSS-PUBLISHER GENERIC SOURCE: PASS**; **005B METRIC LAYER REGRESSION: PASS**; **PROGRESS TELEMETRY: PASS**; **BLIND ARCHON ROUND 3 (`dom-w-azaliach`): ALGORITHMIC_FAIL**; **BLIND DOBREDOMY ROUND 3 (`galaktykaI`): SOURCE_LIMITED_PARTIAL**. The ARCHON house completes at −3.5 % but fails on storeys and on a plan only the published figure chose; its first bad decision is in the 005B metric layer (an overall chain split by a spurious tick, `1035` read `1055`). Not patched; next-stage input. The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005D — DIMENSION-CHAIN INTEGRITY + SPURIOUS-TICK REJECTION + OVERALL-SPAN CONSENSUS + ANALYZER EVIDENCE PACK | `analyzer/dimension-chain-integrity-v1` (from `analyzer/opening-aware-envelope-v1` @ `1b66eb9`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | reviews `7a18d21`; Evidence Pack `cc9f2ea`; metric topology `0a83a0f`; challenge `09c5121`; CI gates `6f3f996`; post-review `3e08681`; matrix and packs `286486e` = **PRE_HOLDOUT_4_SHA** (CI run 120 green); round-4 draw `bbe8172`; sealed blind runs `446207d`; report and status `d7a794f` = final build (CI run 124, the `workflow_dispatch` with the OWNER APK, versionCode 1124, green on its one re-run of two jobs that failed before any test ran; runs 121–123 superseded by the concurrency group); the APK record: the commit after it | Ten verdicts (§ "Where dimension-chain integrity stands"): **DIMENSION CHAIN TOPOLOGY: PASS**; **OCR LABEL-TO-SPAN BINDING: PARTIAL**; **METRIC EVIDENCE INDEPENDENCE: PARTIAL**; **CURRENT e-OZE DEVELOPMENT: PASS**; **LEGACY e-OZE COMPATIBILITY: PASS**; **ANALYZER EVIDENCE PACK: PASS**; **005C BOUNDARY REGRESSION: PASS**; **005C GENERIC SOURCE REGRESSION: PASS**; **BLIND ARCHON ROUND 4 / PROJECT 1 (`dom-w-dabecjach`): ALGORITHMIC_FAIL**; **BLIND ARCHON ROUND 4 / PROJECT 2 (`dom-w-tunbergiach`): ALGORITHMIC_FAIL**. Azalia's spurious tick is rejected and its overall bound across it; both blind houses fail on the overall label's value, misread outside the reader's bounded readings (`1580` → `1501`, `1173` → `1117`). Not patched; next-stage input. The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005E — NUMERIC OCR CANDIDATE LATTICE + GLYPH CONFIDENCE + NON-CIRCULAR SEQUENCE DECODING | `analyzer/numeric-ocr-lattice-v1` (from `analyzer/dimension-chain-integrity-v1` @ `d8ba4e8`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | reviews `39db89c`; lattice `0427773`; metric `af9f2ca`, `d4bf229`, `8b8bd39`; adversaries `a8ba3db`; post-review `ebd64eb`; CI rows and round-4 evidence `9f7423d` = **PRE_HOLDOUT_5_SHA** (CI run 131 green); round-5 draw `0afd751`; sealed blind runs `18295c2`; report and status `dab64d6` = final build (CI run 135, the `workflow_dispatch` with the OWNER APK, versionCode 1135, green at the first attempt); the APK record: the commit after it | Ten verdicts (§ "Where the numeric reader stands"): **NUMERIC OCR CANDIDATE RECALL: PARTIAL**; **MULTI-GLYPH SEQUENCE DECODING: PARTIAL**; **OCR CONFIDENCE CALIBRATION: PARTIAL**; **METRIC EVIDENCE INDEPENDENCE: PASS** (legacy-chain exemption declared); **FALSE CONSENSUS PROTECTION: PASS**; **CURRENT e-OZE: PASS**; **005D CHAIN TOPOLOGY REGRESSION: PASS**; **ANALYZER EVIDENCE PACK: PASS**; **BLIND ROUND 5 PROJECT 1 (`dom-w-modrzewnicy`): ALGORITHMIC_FAIL** (numeric reader: a condensed overall cut into three cells; refused, no scale adopted); **BLIND ROUND 5 PROJECT 2 (`dom-w-morelach`): ALGORITHMIC_FAIL** (envelope, on a right scale). The round-4 houses are fixed generically (dabecjach REPLACED/STRONG at the printed scale; tunbergiach −12.47 % → −0.54 %). Not patched; next-stage input. The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005F — ADAPTIVE GLYPH-COUNT SEGMENTATION + EXTENT-CONSISTENT ENVELOPE | `analyzer/adaptive-segmentation-envelope-v1` (from `analyzer/numeric-ocr-lattice-v1` @ `9b619ec`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | reviews `e6f76d2`; count hypotheses `5eb2a5b`; typed refusal `8906546`; extent conflict and completions `177dfca`; pack layers `489e2b5`; class bars `d910212`; post-review `4fd2f8e`, `65ebbdd`, `2e1889a`, `ac5c5fc`, `f64fda9`, `41e26be` (the matrix's finding); matrix and evidence `65ae015` = **PRE_HOLDOUT_6_SHA** (CI run 145 green); round-6 draw `951a4d0`; sealed blind runs `43c6670`; report and status `05c53c5` (CI run 149 red: the hard-code guard read the preposition in a sealed blind name; one UI-gate timeout); the guard's registry fix `6b22582` (test only) = final build (CI run 151 green at the first attempt, the `workflow_dispatch` with the OWNER APK, versionCode 1151); the APK record: the commit after it | Ten verdicts (§ "Where glyph counts and the envelope stand"): **ADAPTIVE GLYPH-COUNT SEGMENTATION: PARTIAL**; **CONDENSED NUMERIC LABEL RECALL: PARTIAL**; **NUMERIC OCR NON-CIRCULARITY: PASS**; **EXTENT-CONSISTENT ENVELOPE: PARTIAL**; **ATTACHED BODY COMPLETION: PARTIAL**; **TERRACE / FALSE-CLOSURE SAFETY: PASS**; **ANALYZER EVIDENCE PACK: PASS**; **CURRENT e-OZE: PASS**; **BLIND ROUND 6 PROJECT 1 (`dom-pod-milorzebem`): ALGORITHMIC_FAIL** (a confident misread at the right count; refused, no scale adopted); **BLIND ROUND 6 PROJECT 2 (`dom-w-helikoniach`): ALGORITHMIC_FAIL** (upper-plan scale; ground outline). Morelach is fixed generically (−11.54 % → −3.12 %, PASS); modrzewnicy is not (its count is right, its `9` still reads `4`). Not patched; next-stage input. The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005G — OPEN-SOURCE ANALYZER TECHNOLOGY AUDIT + CONTROLLED BAKE-OFF | `analyzer/open-source-technology-audit-v1` (from `analyzer/adaptive-segmentation-envelope-v1` @ `6b4ab1f`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | audit, research harness and report: the commits after `6b4ab1f` on the branch (`git log analyzer/open-source-technology-audit-v1 ^6b4ab1f`); CI run 153 green on `2c6b615`; the CI record: the commit after it | **PASS_BUILDPLAN_ANALYZER_005G_OPEN_SOURCE_TECH_AUDIT_READY_FOR_COORDINATOR** — audit and bake-off only, **no production change** (§ "Where the open-source technology audit stands"). On the same 775 crops (103 real, 672 synthetic) the production reader trusts 309 readings and 75 are wrong; PaddleOCR PP-OCRv6 tiny (official ONNX, Apache-2.0, 4.46 MB) is wrong in 4 of 707 (real: 103/103 exact, 0 of 99). It runs as ONNX Runtime Web (WASM) inside the existing Node-18 analyzer bundle, bit-identical across Node 18/22 and arm64 V8. **ADOPT_NEXT:** PP-OCRv6 tiny on onnxruntime-web, as an ensemble member with a stability bracket (005H). PILOT: PDF.js document evidence (after 005H). REJECT: ONNX Runtime Android (telemetry provider + permissions ≥ 1.29, second engine), Tesseract, ML Kit, OpenCV Android, every pretrained floor-plan model (weights/data) |
| STAGE BUILDPLAN-ANALYZER-005H — EXTERNAL NUMERIC RECOGNISER ENSEMBLE + ARM64 DEVICE PARITY + FRESH BLIND ROUND | `analyzer/external-numeric-recogniser-v1` (from `analyzer/open-source-technology-audit-v1` @ `c6fe174`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | recogniser, seam, rule, packaging, self-test, tests, CI `d04ebc4` (CI 155 red: a bundle job without the model); red-team fixes `d14304c` (CI 156 red: the worker's loader copy under `/tmp` on Android); the Android loader copy and coded failures `5315ff8` = **PRE_HOLDOUT_7_SHA** (CI run 157 green); round-7 draw `6e931ee`; blind runs, parity, measurements `85ccf42`; report and status `863b525` = final build (CI run 160 green at the first attempt, the `workflow_dispatch` with the OWNER APK, versionCode 1160, APK sha256 `c9cf22da…`); the APK record: the commit after it | Eleven verdicts (§ "Where the external numeric recogniser stands"): **EXTERNAL NUMERIC RECOGNISER INTEGRATION: PASS**; **OCR ENSEMBLE NON-CIRCULARITY: PASS**; **NUMERIC TARGET LABELS: PARTIAL**; **NODE PARITY: PASS**; **X86 EMULATOR PARITY: PASS**; **ARM64 DEVICE PARITY: PENDING** (no phone reachable; QEMU arm64 MATCH is supplementary only); **OCR MEMORY / LIFECYCLE: PASS**; **EVIDENCE PACK: PASS**; **CURRENT e-OZE: PASS**; **BLIND ROUND 7 PROJECT 1 (`dom-pod-jarzabem`): ALGORITHMIC_FAIL** (label binding between parallel chains; not OCR); **BLIND ROUND 7 PROJECT 2 (`dom-w-arkadiach`): PASS** (decided by the external reader). The terminal line is PARTIAL |
| STAGE BUILDPLAN-ANALYZER-005I — PARALLEL DIMENSION TOPOLOGY + BOUNDARY OBSERVATION BAKE-OFF + FRESH BLIND ROUND 8 | `analyzer/dimension-topology-boundary-bakeoff-v1` (from `analyzer/external-numeric-recogniser-v1` @ `29ab643`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | topology `c150896`; council fixes `bc22547`, `16bcd73`, `c0ad2e8` (the frozen production code); Track B research `c90ffd9` … `bfcfb1f`; development matrix and records `869cb01` = **PRE_HOLDOUT_8_SHA** (CI run 169 green); round-8 draw `0c67728`; blind round, report and status `a7f009a` = final build (CI run 172 green at the first attempt, the `workflow_dispatch` with the OWNER APK, versionCode 1172, APK sha256 `70b4ff90…`); the APK record: the commit after it | **DIMENSION TOPOLOGY: PARTIAL** — the blind-7 label-binding defect is fixed generically and `dom-pod-jarzabem` now completes; OCR byte-identical; no development verdict changed; but both blind-8 houses are ALGORITHMIC_FAIL on boundary interpretation downstream of a correct metric. **BOUNDARY OBSERVATION BAKE-OFF: PASS_RESEARCH**, BEST_BOUNDARY_CANDIDATE **NONE** (ELSED DEFER, DeepLSD REJECT, MobileSAM REJECT), PRODUCTION_INTEGRATION NONE_IN_005I. INHERITED ARM64 DEVICE PARITY: PENDING. Terminal line PARTIAL (§ "Where the dimension topology and the boundary bake-off stand") |
| STAGE BUILDPLAN-ANALYZER-005J — FLOORPLAN INTELLIGENCE TECHNOLOGY AUDIT + VISUAL REFEREE OPPORTUNITY MAP + TRAINING ROUTE | `analyzer/floorplan-intelligence-audit-v1` (from `analyzer/dimension-topology-boundary-bakeoff-v1` @ `64b78b4`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | research harness, artifacts and report: the commits after `64b78b4` on the branch (`git log analyzer/floorplan-intelligence-audit-v1 ^64b78b4`); BuildApp CI run 37514203211 on `d287aba` (the last content commit): 38 jobs pass, 2 skipped, **1 red** — the Android UI evidence gate (`VerticalSliceDeviceTest`), red on both attempts on a code path this stage did not touch | **PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005J_CI_UI_EVIDENCE_RED`) — research and audit only, **no production change** (§ "Where the floor-plan intelligence audit stands"). Small VLMs (Florence-2, SmolVLM2, Moondream) at or below chance on BuildPlan's closed questions; no commercially clean floor-plan model exists; a from-scratch BuildPlan-trained UNet-lite (6 MB) is a clean research proof. In an oracle replay of the frozen code, a deterministic drawn-gap upgrade completes `dom-w-gozdzikowcach`'s footprint exactly as a perfect witness does, and nothing moves a verdict. **PRIMARY_NEXT: NO_AI_YET** (005K: per-gap evidence records, a sealed fresh-sheet gap set, the deterministic upgrade measured on it). SECONDARY_LATER: TRAIN_BUILDPLAN_WALL_MODEL as the challenger. REJECT: small-VLM referee, every pretrained floor-plan model |
| STAGE BUILDPLAN-ANALYZER-005K — GAP EVIDENCE + SEALED FRESH-SHEET GAP SET + DETERMINISTIC DRAWN-GAP RULE | `analyzer/gap-evidence-drawn-gap-v1` (from `analyzer/floorplan-intelligence-audit-v1` @ `1314df7`; pushes also to `claude/new-session-3kzcgh`, except the seal-to-evaluation commits; Legacy untouched) | Phase 0 `b747440`; production `c244ff7` (rule OFF); freeze `892853e` (FREEZE_SHA); manifest seal `70aa0a4`; label seal `6672a89`; evaluation `591197d`; council fixes `44f7128`; closing: the commit that carries this row. CI: runs 37533180890 (`b747440`), 37539569712 (`892853e`) and 37546736072 (`2f57f90`, the last content commit) green, UI evidence gate included | **PASS** (`PASS_BUILDPLAN_ANALYZER_005K_GAP_EVIDENCE_READY_FOR_COORDINATOR`) — see § "Where the gap evidence stands (STAGE BUILDPLAN-ANALYZER-005K)". UI evidence harness fixed (test code only); per-gap evidence records (boundary evidence 1.2.0, Evidence Pack 1.2.0); a sealed fresh-sheet set of 60 gaps (14 projects, ARCHON + DobreDomy) labelled by blind AI sub-agents (not human); **DRAWN_GAP_RULE: INSUFFICIENT_EVIDENCE — stays OFF** (10 resolved negatives, none an open side; a known recess-mouth closure path). No production decision changed; no OWNER APK; blind round 9 NOT_RUN_BY_DESIGN. **NEXT: FIX_STOREY_COUNT** |
| STAGE BUILDPLAN-ANALYZER-005L — STOREY REGISTRATION + PER-STOREY FOOTPRINT STACKING + FRESH BLIND ROUND 9 | `analyzer/storey-registration-mass-stacking-v1` (from `a70047f`; pushes also to `claude/new-session-3kzcgh`, batched while a CI run was in flight; Legacy untouched) | production `e849cbc`…`cee78c8` (council-closed); freeze `8f5f3c5` (PRE_HOLDOUT_9_SHA, CI 37595482179 green); blind round `591e857`; closing: the commit that carries this row (final CI and OWNER APK: run 193 on `99b0eea`, green; OWNER APK versionCode 1193) | **PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005L_BLIND9_BODY_RELATION_FAIL`) — see § "Where storey registration stands (STAGE BUILDPLAN-ANALYZER-005L)". Storey registration and support are rebuilt on walled bodies and wall-on-wall correspondence, and per-storey footprints reach the emitted model. A06 and A07 FAIL → PASS (with żurawkach and tunbergiach), no PASS row turns FAIL, garage safety and non-circularity hold, M1–M10 are killed. Blind 9: #1 `dom-w-murajach` ALGORITHMIC_FAIL on a recessed-entrance / garage-door body relation upstream of the storey work (it failed at the 005K code too), #2 `dom-w-cieszyniankach` PASS. **NEXT: FIX_RECESSED_ENTRANCE_BODY_RELATION** |
| STAGE BUILDPLAN-ANALYZER-005M — VISUAL REFEREE V2: MULTISCALE SMALL-VLM BAKE-OFF + TEACHER/STUDENT DISTILLATION FEASIBILITY | `analyzer/visual-referee-v2-distillation-audit-v1` (from `analyzer/storey-registration-mass-stacking-v1` @ `47811e0`; mirrored to `claude/new-session-3kzcgh` at checkpoints, final HEAD on both; Legacy untouched) | research harness `research/analyzer-005m/`, artifacts `stage-reports/artifacts/analyzer-005m-vr2/` and the report: the commits after `47811e0` on the branch; final CI: run 37798078813 on `776295c`, success 30/30 | Research only, **no production change** (freeze IDENTICAL; no weight in Git history). Four small VLMs (Qwen3-VL-2B/4B, InternVL3.5-2B, SmolVLM2-2.2B) through llama.cpp on CPU in five input modes; phase 1 30 questions, phase 2 152 (best three). Best (point estimate): **Qwen3-VL-2B, mode D: CONFIDENT_WRONG_RATE 30.9 %** (= its error rate; real 23 %), never abstains; fails the counterfactual pairs, global and local alike (2/10 both right is chance level); beats a truth-blind prior on real questions, not a fitted class-aware one. Right on 29/30 real body-relation questions, a post-hoc lead only. Teacher Qwen3-VL-8B RUN (CPU, Q4_K_M): under constrained decoding one answer for both members of 20/21 counterfactual pairs. Student DEFERRED_ENV (CPU probe 31 s/step; vrgen2 2.1's abstention target is class-determined, so the dataset builder refuses it). Gemma 3n gated. **NEXT: RETURN_TO_DETERMINISTIC_BODY_RELATION** |
| STAGE BUILDPLAN-ANALYZER-005N — COMPOUND FACADE MOUTHS + RECESSED ENTRANCE / GARAGE BODY RELATION + FRESH BLIND ROUND 10 | `analyzer/compound-facade-atomic-intervals-v1` (from `analyzer/visual-referee-v2-distillation-audit-v1` @ `5957e3a`; every push also to `claude/new-session-3kzcgh`; Legacy untouched) | production `02af9cb`…`4e12ce5` (council rounds 1 and 2 closed); freeze `d787397` (PRE_HOLDOUT_10_SHA, CI 38297543325 green); blind round `f70700a`, `bfb9499`; closing: the commit that carries this row (final CI and OWNER APK: run 212 on `f091d15`, green; OWNER APK versionCode 1212) | **PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005N_BLIND10_METRIC_EXTENT_FAIL`) — see § "Where compound facades stand (STAGE BUILDPLAN-ANALYZER-005N)". Wide facade gaps are cut at source-supported separators (wall returns, facade piers) into atomic intervals, each decided on its own evidence; a recess keeps its mouth open and its back wall closes the building; a wall-joint extent keeps an attached garage. Gozdzikowcach's merged 7.76 m OPEN_SIDE is gone (first bad now MODEL_EMISSION); murajach was not this root (extent, then METRIC). No development verdict changes, M1–M14 killed, performance 0.97×/1.01×. Blind 10: #1 `dom-w-glogownikach` METRIC, #2 `dom-w-akebiach` EXTENT, both ALGORITHMIC_FAIL; TARGET_CLASS_EXERCISED NO. **NEXT: OTHER_MEASURED_RESIDUAL (scale from printed dimensions)** |
| STAGE BUILDPLAN-ANALYZER-005O — METRIC EVIDENCE RESCUE + TARGETED OPEN-SOURCE ALGORITHM BAKE-OFF | `analyzer/metric-evidence-oss-bakeoff-v1` (from `analyzer/compound-facade-atomic-intervals-v1` @ `b680cd4`; every push mirrored to `claude/new-session-3kzcgh`; Legacy untouched) | pre-registration `158f81c` (before any challenger), addendum `41d0a73`; results `0123ac2`; closing: the commit that carries this row (final CI in the report §P) | Research only, **no production change** (freeze IDENTICAL; no APK). See § "Where metric evidence stands (STAGE BUILDPLAN-ANALYZER-005O)". Glogownikach's first bad metric operation is plan resolution's as-printed view (wrong when stated on 55.5 % of 782 transcribed real labels) ignoring an ensemble that had read 541/870 (PP-OCRv6 corroborating: 0/507 disagree with the transcription of the same crop). M1 (abstain when the readers of one ink disagree, image-free) cuts stated-wrong as-printed values 372 → 122 and builds glogownikach at the correct scale (still FAIL on footprint −8.04 %); 0 known-good model change, 0 false-confident scale on 44 cases; jarzabem switches copy with changed open-side/terrace semantics (still FAIL). M2/M3 give kosacce-area-alone a refusal reason asserting a wrong scale (adverse); M2 no gain. Murajach: refusal correct (page vote ~58 % wrong; orientation + line extraction). Akebiach: NO_KERNEL_BOTTLENECK; PDF.js not on the failing path (DEFER). **NEXT: 005P — plan resolution reads statements through the existing ensemble (M1), own freeze + fresh blind** |
| STAGE BUILDPLAN-ANALYZER-005P — ARCHITECTURE-FIRST AUDIT + METRIC GUARD (PLAN RESOLVER 1.5.0) + FRESH BLIND ROUND 11 | `analyzer/metric-ensemble-as-printed-guarded-v1` (from `5906afa`; every push mirrored to `claude/new-session-3kzcgh`; Legacy untouched) | audit checkpoint `191b926` (before any production edit); pre-registration before any challenger, addendum A (N1a) `bc4f6c3` before any N1a run; freeze `PRE_HOLDOUT_11_SHA 6f4d7ca` (CI 38425412552 green, attempt 1); blind ledger `fc0f6a6`, sealed verdicts `adbeb1c`; closing: the commit that carries this row | **One production change**, `packages/reconstruction` only: plan resolver 1.5.0 (N1a — in the source-conflict test a contested statement's doubt never helps the accuser, and a reading the registration's own metric solution cites cannot vouch for it; withdrawals traced and left as an AMBIGUOUS gap). 44 rows: 2 decision paths change (glogownikach refused → completed at the correct 2.6234 cm/px, still ALGORITHMIC_FAIL −8.04 %; eoze share only), 0 known-good model change, 0 new trigger, 0 false-confident scale; P1/P2/P3 (005O M1 family) not admissible. 30/30 mutants, three review rounds (0 P0), perf within noise. Blind 11: miniaturka PASS, krasnokwiatach ALGORITHMIC_FAIL (TOPOLOGY_BOUNDARY at a correct scale, identical under 1.4.0); target class not exercised. See § "Where the metric guard stands (STAGE BUILDPLAN-ANALYZER-005P)". **PARTIAL.** NEXT: the walled envelope reconciled with a STRONG printed chain extent (`plan-decomposition`) |
| STAGE BUILDPLAN-ANALYZER-005Q — SOURCE-GROUNDED EXTERIOR BOUNDARY: AUDIT, BAKE-OFF, FAIL-CLOSED WALL STRIP (LAYOUT 1.2.0) + FRESH BLIND ROUND 12 | `analyzer/source-grounded-exterior-boundary-v1` (from `04d5568`; every push mirrored to `claude/new-session-3kzcgh`; Legacy untouched) | pre-registration `21c99bf` (before any challenger), addendum A `c56585b` (before N1a ran), B `3d4729d`, C `542b0f5` (before PROD3, the replay of record); freeze `PRE_HOLDOUT_12_SHA 7eddd7b` (CI 38514679088 green on attempt 2 after one re-run of the Android UI evidence gate's Compose race); blind ledger and sealed verdicts `a673849`; closing: the commit that carries this row | **One production change**, `packages/reconstruction` only: layout inference 1.2.0 (N1a, amended by two review rounds — narrowing and naming only). A strip of wall-thick ink between a body cut on an exterior wall's inner face and the plan's extent is named as an AMBIGUOUS outer-face gap and never read as a recess, return or terrace; the ring and MASS say SOURCE_DERIVED; a platform outlined beyond it is named, not built; nothing moves. 46 rows: only glogownikach changes (3 terraces and 2 recess returns gone, exact inner-face ring → SOURCE_DERIVED, two faces named; still ALGORITHMIC_FAIL −8.04 %); 0 known-good change. C1 (outer-face line) safe on area but re-binds openings without evidence; C2 fabricates (akebiach courtyard, A05, jarzabem). Krasnokwiaty unchanged (PIER family). Tests 122 synthetic + G10 at unit level; 38/40 mutants; reviews 0 P0; perf ratio max 1.04. Blind 12: tymianku PASS, daliach PASS (= OLD), target class not exercised; daliach shows the PIER family (terraces over a garage floor). See § "Where the exterior boundary stands (STAGE BUILDPLAN-ANALYZER-005Q)". **PARTIAL.** NEXT: a face-correction stage (C1 idea + evidence-only opening re-binding + per-stretch faces) |
| STAGE BUILDPLAN-ANALYZER-005Q-OCR — FULL-PLAN TEXT DETECTION (PaddleOCR) + DIMENSION BINDING, RESEARCH (LEAN) | `analyzer/paddleocr-full-plan-binding-research-v1` (from `0aaa31f`; every push mirrored to `claude/new-session-3kzcgh`; Legacy untouched) | pre-registration `1343c6b` (before any score), addendum A `38664f3` (before the first score), scores + addendum B `6d9bb9a`, addendum C (two focused reviews) and closing: the commits after it | **Research only, production freeze IDENTICAL.** 9 sheets / 7 families, local truth only (no image to any remote model). Independent PP-OCRv6 tiny detector on the full page (B1), read by the deployed recogniser, vs the incumbent crop-first path (B0): on the contender-independent truth tier B0 detects 45/51, B1 46/51; on 110 primary labels B1 adds 1 new correct value; only 4 labels are never proposed. The loss is downstream: 33 read-right-not-bound, 26 statement values rewritten (23 CHAIN_CORRECTED, 5 against a correct token: 1385→1382, 1020→1010 …), 6 not kept by the ensemble; 49/67 registration anchors are CHAIN_CORRECTED. Blind geometric binding (B2) 17/1 vs B0 13/2/4 on 19 binding-truth labels (none on Muraje); no false-confident scale. NO_GAIN for discovery. See § "Where full-plan OCR and binding stand (STAGE BUILDPLAN-ANALYZER-005Q-OCR)". **PASS_RESEARCH.** NEXT (for OWNER authorisation): a narrow integration experiment at the chain/decision boundary; 005R unchanged, pending |
| STAGE BUILDPLAN-ANALYZER-005Q-CHAIN — EVIDENCE INTEGRATION: INK → DIMENSION LINE → CHAIN → SCALE → 3D, RESEARCH | `analyzer/ink-first-chain-binding-integration-research-v1` (from `cd0c513`; every push mirrored to `claude/new-session-3kzcgh`; Legacy untouched) | causal map `66a22ce` (before any challenger), pre-registration `30f8a04`, addendum A `a59330e` (before challengers), B `19c4bc4` (after C1's first score, disclosed), C `a329a39` (after three reviews); closing: the commits after it | **Research only, production freeze IDENTICAL.** First bad decision is in the chain, not OCR: substitutions vote the legacy scale, the scale picks a reading inside a span with no substitution penalty, CHAIN_CORRECTED values anchor the registration of the scale that chose them (627 anchors at the base), and a correct ink never re-enters the chain (`sameEntries`/`rereadable`: 25 read-right-bound-but-unstated labels). Six challengers on the same 48 development rows with full extract→solve replays: C1 ink-first, C2 geometric span, C3 no scale-routed orientation, N1 re-read gate (own algorithm), C4, C1N1. None adoption-eligible: every one fails G1 with material known-good changes (C3 2 … C4 14), G2 and G3. C1: verified-binding correct labels 5 → 10 (41 incl. unverified, 12 on implausible spans), PASS 21 → 17, new false-confident results (kosacce +11.2 %, S1 registration +78 %), one ink stated on two spans. N1: verified 5 → 15, PASS 21, but marcowki loses a balcony, jarzabem its porch, S4 Y +5 %. Reviews: 2 P0 + 6 P1 (scorer/gate) fixed with 11 negative tests; mutations 8/8 killed; S1/S2 hold. See § "Where evidence integration stands (STAGE BUILDPLAN-ANALYZER-005Q-CHAIN)". **PASS_RESEARCH, NONE.** NEXT (for OWNER authorisation): span from geometry → ink value once → anchor, never the reverse; 005R unchanged, pending |
| STAGE BUILDPLAN-ANALYZER-005R — VISUAL ASSET ROUTER + EXTERIOR OBSERVATIONS AS RESEARCH JSON, RESEARCH | `analyzer/visual-asset-exterior-json-research-v1` (from `39061db`; every push mirrored to `claude/new-session-3kzcgh`; Legacy untouched) | pipeline audit `c1ab121` (before any experiment), pre-registration `bdd50b8` (before truth and any contender run), addendum A `cfe95ab` (before any V2 output was read), B `da66e48`, C (after three reviews; closing commits after it) | **Research only, production freeze IDENTICAL.** First bad operation located: `archon.ts:98` maps every "wizualizacja" to PERSPECTIVE_RENDER (no interior class) and `analyze.ts:164` feeds them to the facade extractors — all 107 EVAL interior lineage groups reach them. Corpus: 50 ARCHON editions, 1 352 assets, 761 lineage groups, DEV 20 / EVAL 14 families; DobreDomy, Archipelag, Domy w Stylu SOURCE_NOT_USABLE (terms); truth = publisher page structure, HUMAN_LABELS_NOT_RUN. Contenders V0a (production), V0b, V1 (Node CV + CART), V2 (OWL-ViT B/32, local), N1 (own fusion); V3 NOT_RUN_PREVIOUS_005M_SAFETY. Preregistered truth: 0/20 EVAL exterior renders correct for every contender. After the two truth defects reviewer B found (post-hoc): V1 46/46 but family-bootstrap risk bound 6.15 % > 5 %, and its routing flips under letterboxing (97.7 %) — a format shortcut. V2: routing degenerate, detector finds 0 pergolas/carports/canopies/terraces/steps/posts on synthetic truth, 253 windows on real interiors. Research JSON contract (closed schema, 24 of 25 red-team bypasses as tests and the 25th in the assembler, 13/13 mutations) holds; hard gates 0 — by abstention. See § "Where the visual asset study stands (STAGE BUILDPLAN-ANALYZER-005R)". **PARTIAL_RESEARCH, NO_SAFE_VISUAL_CANDIDATE.** 005S not started |
| STAGE BUILDPLAN-ANALYZER-005R-ROUTER — SOURCE-ROLE GUARD: WHY INTERIORS REACH THE FACADE EXTRACTORS, RESEARCH | `analyzer/visual-source-role-guard-v1` (from `8d41456`; Legacy untouched) | freeze start `67d2cf8`; audit + pre-registration `014781c`; addendum A `0992344` (both before any candidate ran); closing: the commits after it | **Research only, production freeze IDENTICAL, PRODUCTION_CHANGE NONE.** First unsafe *deterministic* evidence assertion: `analyze.ts:164-166` routes every PERSPECTIVE_RENDER frame (interiors among them) into the orthographic facade extractors, while every consumer of their output (metrics, cross-view identity, registration) reads orthographic frames only; the ledger then claims a depth-order check no code performs (`reconstruct-v2.ts:1177`). The role `archon.ts:98` is correct but scene-less; carousel position is never read. R1 (typed page witnesses): 0 assets with two independent scene witnesses, so a scene gate (R2) gates nothing; HUMAN truth NOT_RUN (a local 300-item spot review is prepared, optional). Own N1 (projection gate, no scene classification) on 37 ARCHON DEV rows (DobreDomy refused): 23 models byte-identical + 14 identical typed refusals, orthographic evidence and metric content identical, 18/18 ledger rows only lose perspective evidence (67 cameras identical), deterministic under shuffle, 6/6 mutants killed — but P4, P5 and P7 fail **as preregistered** (the extractor's own recess gaps were not enumerated; a wall-clock field the incumbent also fails), so the preregistered rule gives NO_SAFE_ADOPTION; post-hoc corrections do not change it. No blind (no behaviour change), ARM64 PENDING. See § "Where the source-role guard stands (STAGE BUILDPLAN-ANALYZER-005R-ROUTER)". **NO_SAFE_ADOPTION.** NEXT (for coordinator approval): 005R-ROUTER-N1-ADOPT with predicates fixed before the run and a fresh blind 13; 005R-EXTERIOR and 005S not started |
| STAGE BUILDPLAN-ANALYZER-005R-EXTERIOR — SOURCE-LINKED EXTERIOR EVIDENCE JSON (TRUTH LEDGER, B0/B1), RESEARCH | `analyzer/exterior-scene-feature-evidence-v1` (from `bfaf286`; mirror untouched; Legacy untouched) | one commit (the one carrying `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_EXTERIOR_TRUTH_JSON.md` and this row); preregistration sealed mechanically by script hashes, addenda A–E | **Research only, FREEZE IDENTICAL, PRODUCTION_CHANGE NONE, HUMAN_TRUTH NOT_RUN.** 12 families / 14 editions (OWNER's `m3ea…` kept apart from Rarytasy 5 (G2E) `m84f…`) / 36 lineage groups / 76 assets + 159 extended interior negatives, all already local, no network, no image shown to any model. B1 (page structure + caption class + product claims + plan schedule + sealed N1v technical features, no pixels, no weights) passes G1–G7 (G5 failed once on anchor order, fixed in addendum B; the F3 laundering residual fixed in addendum C): 0 interiors promoted (12 + 113), 0 metric authority from 47 perspective proposals. B1's preregistered 15 'corroborations' (GARAGE 9, TERRACE 6) shrink to 2 (TERRACE) under the post-audit strict recount: the garage evidence is publisher spec-sheet consistency (9 yes / 5 no), not an orthographic reading; UNKNOWN_ASSEMBLY 10 technical-only. Independent audit: no P0; the validator accepted 10/14 forgeries, fixed (14/14 refused). Not supported: pergola, carport, canopy, columns, balcony, loggia, railing (claims or nothing); frame-level visibility 0/19 resolved. See § "Where exterior evidence stands (STAGE BUILDPLAN-ANALYZER-005R-EXTERIOR)". **PARTIAL_RESEARCH_INSUFFICIENT_TRUTH.** NEXT (for coordinator approval, not authorized here): an independent-evidence stage — local OWNER spot review of feature visibility; 005S not started |
| STAGE BUILDPLAN-ANALYZER-005R-EXTERIOR-OWNER-TRUTH-PACK — LOCAL OWNER REVIEW PACK, RESEARCH TOOLING | `analyzer/exterior-owner-truth-review-pack-v1` (from `47bafa6`; mirror untouched at `bfaf286`; Legacy untouched) | one commit (the one carrying `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_EXTERIOR_OWNER_TRUTH_PACK.md` and this row); preregistration written before any code, addendum A before the page logic | **Research tooling only, FREEZE IDENTICAL, PRODUCTION_CHANGE NONE, HUMAN_TRUTH NOT_RUN.** An offline review page (`research/analyzer-005r-exterior-owner-review/review.html`, closed CSP, local files hashed by SHA-256, blob: display only) over a deterministic, source-free queue of 60 questions (34 priority on 9 images) on 35 images / 35 lineage groups / 14 editions: all 19 abstained B1 feature-visibility questions, look-alike partners not taken from publisher claims, scene questions for B1-abstained renders, interiors and the two structure-conflict controls, one feature per elevation. OWNER `m3ea…` accepts only its own bytes (never Rarytasy 5 G2E `m84f…`); byte-shared groups get one non-propagated question. Blind phase → seal (SHA-256) → technical cross-check that never overwrites the blind answer (conflicts kept) → deterministic JSON/CSV export with a validating import (the seal is a consistency check, not a signature; one independent audit: one P0 — tier leaked claims — fixed by per-image tiers). No publisher pixel is in the repository or was viewed by any model; the OWNER saves images from the 14 public project pages (HEAD-only check: 9/9 priority images still linked, same address and length; bytes verified only by the page's own hash). Tests: pack 8/8, core 12/12, Chromium smoke with synthetic images OK (0 external requests), isolation 71/71. Class accuracy NOT_MEASURED. See § "Where the OWNER truth pack stands". **READY_FOR_OWNER_LOCAL_REVIEW.** NEXT (for coordinator decision): OWNER runs the 34-question priority batch; any evaluation is a separate preregistered stage; 005S not started |
| STAGE BUILDPLAN-ANALYZER-005S-N1-TECHNICAL-OPENINGS — SOURCE-GROUNDED OPENING BINDING, ONE BOUNDED STAGE | `analyzer/005s-technical-openings-n1` (from `7ceb4b0`; mirror untouched at `bfaf286`) | one commit (the one carrying `stage-reports/STAGE_BUILDPLAN_ANALYZER_005S_N1_TECHNICAL_OPENINGS.md` and this row) | **ZERO production edits.** Openings already take position and width from plan gaps + printed callouts; registered (rendered) elevations only give sill/head through a contrast-band reader that hits 31/72 plan gaps and 5/36 blank wall spans on 21 registered views in 11 rows, with no view showing a mis-bound facade beyond noise; 11/23 built rows have no registrable elevation (checked case: wall-band-only extents, refusal correct); one emission refusal (rarytasy-g2e OPENINGS_OVERLAP) is not elevation-bound and undecidable without the drawing. OWNER export intake: 60/60 manual-fallback, 0 byte-verified, 29 ambiguous negatives — summary only, never geometry truth. Solver-only replay harness added under `research/analyzer-005s-openings/` (reproduces sealed N1 models byte for byte). **NO_SAFE_TECHNICAL_OPENING_CANDIDATE.** NEXT (coordinator decision): a technical line-elevation/section source, or eave-datum registration for the 11 rows without elevations |
## Current capabilities

- **CanonicalBuildingModel** (`packages/model`): versioned Zod schema
  (`buildapp.canonical-building-model` **1.6.0**; 1.5.0 added `terraces`
  and roof edge members, 1.6.0 the architectural language — roof planes and
  edges, wall panels, platforms, exterior step runs, assemblies, typed
  relationships, member roles and end cuts, see
  `docs/ARCHITECTURAL_LANGUAGE.md`), explicit units and world
  frame recorded in every file, stable ids, evidence vocabulary (SOURCE_EXACT …
  UNRESOLVED) per object and per property, referential and geometric
  validation with named codes, deterministic canonical JSON save/load.
  Schema 1.2.0 (BUILDAPP-01) adds raked opening heads (`Opening.head`),
  multi-leaf openings (`Opening.leaves`), explicit window mullions, and the
  `roofOpenings` (ROOFLIGHT / PENETRATION) and `rooflights` collections,
  with codes `FILL_PROFILE_UNSUPPORTED`, `OPENING_LEAF_INVALID`,
  `OPENING_LEAF_LEVEL_MISMATCH`, `OPENING_LEAF_NOT_PARALLEL`,
  `UNKNOWN_ROOF_OPENING`, `ROOF_OPENING_OUTSIDE_HOST`,
  `ROOF_OPENING_CROSSES_RIDGE`, `ROOF_OPENINGS_OVERLAP`,
  `ROOF_OPENING_FILLED_TWICE`, `ROOF_PENETRATION_MISMATCH`.
  Schema 1.3.0 (BUILDAPP-01A) adds real staircases (`Stair` PLACEHOLDER |
  FLIGHTS with FLIGHT / WINDER / LANDING segments and `layoutStair`), slab
  holes (`Slab.holes`, a hole may touch the outline), roof cut modes
  (`RoofOpening.cut` VERTICAL | NORMAL_TO_ROOF), composite doors
  (`Door.assembly` of LEAF / GLAZED / PANEL panels) and the
  `surfaceRegions` collection (a finish band on a wall face with no
  thickness of its own), with codes `SLAB_HOLE_OUTSIDE`,
  `SLAB_HOLES_OVERLAP`, `STAIR_RISE_INVALID`, `STAIR_LAYOUT_INVALID`,
  `STAIR_OUTSIDE_FOOTPRINT`, `DOOR_ASSEMBLY_INVALID`,
  `SURFACE_REGION_HOST_INVALID`, `SURFACE_REGION_OUTSIDE_HOST`.
  Schema 1.4.0 (BUILDAPP-03) adds the `linearSolids` collection: a generic
  `LinearSolid` is a rectangular bar between two 3D points with its own
  cross-section basis (`width` seen in elevation, `depth` proud of the host,
  an optional `rollDeg`), hosted on a wall, roof or slab — the primitive a
  facade band, a beam, a portal reveal, a fin or a parapet compiles to, with
  codes `LINEAR_SOLID_DEGENERATE` and `LINEAR_SOLID_HOST_INVALID`.
  **Explicit schema evolution**: 1.0.0, 1.1.0, 1.2.0 and 1.3.0 files migrate on
  load through explicit chained steps (empty collections added, one
  `SCHEMA_MIGRATED` warning and one `meta.notes` entry per step, geometry
  unchanged — tested against the frozen demo files at every version and the
  BUILDAPP-01 Marcówki freeze); a file stating an older version but carrying
  newer collections is refused; other versions are refused
  (`UNSUPPORTED_SCHEMA_VERSION`).
- **Wall topology** (`packages/model/src/topology.ts`): `WallJunction`
  records (CORNER with an owner, BUTT, T) and `WallRing` records; a
  line-arithmetic resolver derives every wall end's physical cut on its outer
  and inner face (owner-through corners exact at any angle, reflex corners
  extended into the notch, butt/T against the host's physical face). Named
  validation: `JUNCTION_GAP` / `JUNCTION_OVERSHOOT` (measured),
  `JUNCTION_PARALLEL_WALLS`, `JUNCTION_SELF_REFERENCE`,
  `JUNCTION_OWNER_NOT_PARTICIPANT`, `JUNCTION_LEVEL_MISMATCH`,
  `ENDPOINT_JUNCTION_CONFLICT`, `BUTT_OFF_HOST`, `T_JUNCTION_POSITION`,
  `WALL_CONSUMED`, `OPENING_IN_JUNCTION_ZONE`, `WALLS_OVERLAP` (undeclared
  plan overlap between walls is now a model error), `RING_DEGENERATE`,
  `RING_NOT_CLOSED`, `RING_LEVEL_MISMATCH`, `UNKNOWN_JUNCTION`, warning
  `JUNCTION_KIND_MIX`. Nothing is repaired.
- **Building DSL** (`packages/commands`): 27 typed commands — the 25 of
  BUILDAPP-00A plus `cutRoofOpening` and `placeRooflight`; `cutOpening`
  takes `head` (RAKED) and `leaves`, `placeWindow` takes `mullions`.
  `createWallRing` (natural footprint polygon → walls, corner junctions and
  a ring), `createWallJunction`, inline `startJunction` / `endJunction` on
  `createWall`. Removal cascades wall → junctions → rings, roof → roof
  openings → rooflights, chimney → penetrations; a leaf wall's removal
  strips the leaf. `BuildingSession` with undo/redo.
- **Demo building** (`packages/demo`): two storeys, both exterior rings from
  `createWallRing` on the 10 × 8 footprint, interior partition with
  T-junctions, garage wing with corner junctions and a T into the main
  body, gable main roof, flat garage roof, 11 windows, 4 doors, 5 rooms,
  3 slabs, balcony with 3 railings, chimney, stair placeholder — built only
  from commands, no wall endpoint trimmed by a thickness (architecture test).
- **Marcówki reference** (`packages/reference-marcowki`, BUILDAPP-01):
  *Dom w marcówkach (GE)* transcribed from the researched source truth into
  145 Building DSL commands — evidence sources, 58 facts with statuses, the
  one frame transform `z_app = 13.60 − z_ref`, `marcowkiCommands()`,
  `createMarcowkiReferenceBuilding()` (a byte-equal replay), expected
  metrics, a 24-entry unresolved ledger; metric proofs by independent
  oracles (14.60 m depth, 1.00 m recesses, ring closure, twelve real
  facade openings incl. three raked gable windows against the printed
  callouts, 40° roof, rooflights, chimney penetrations, balconies, glass
  balustrades, 18 rooms, 11 interior doors), a 13-item mutation catalogue,
  a frozen fixture the model and geometry packages load and compile
  without the package, and `npm run audit:marcowki`. See
  `docs/MARCOWKI_REFERENCE_MODEL.md`.
- **Geometry compiler** (`packages/geometry`): walls compiled over their
  resolved physical extent (core + skewed end zones on one watertight grid),
  real through-openings including raked heads (head line on grid
  diagonals, sloped reveal) and multi-leaf cuts, flat / polyline /
  roof-following tops evaluated over the physical span (with breaks where
  the soffit crosses the nominal height), gable and flat roofs with
  vertical-prism roof openings (watertight band tiling, reveals) and
  rooflight fills, window (trapezoid under a rake, explicit mullions) and
  door fills, slabs, balconies, railings, chimneys, room markers, stair
  placeholders; every mesh keeps its semantic owner (a corner block belongs
  to exactly one wall; roof reveals carry `hostRoofId`).
- **Verification oracles** (`packages/verification`): volume, manifold, ray
  casting, material runs, `unionMaterialRuns` over several solids,
  shared-volume estimate, plane pitch, the independent storey
  **ring-closure oracle** (`ringClosureReport`: edge and corner probes,
  measured gaps, overlaps, reversed walls), and since BUILDAPP-01
  `depthProbeReport` (recess depth over a grid of rays), `lineCoverage`
  (material along a segment) and `pointInPolygon` (plan adjacency).
- **Editor store** (`packages/editor`): command → model → compile → notify,
  selection, hide/show/isolate (rings and junctions isolate their walls,
  roofs their openings and rooflights), storey isolation, roof toggle
  (hides the roof family), save/load, scene tree with a per-level Topology
  group and roof openings under their roof, `describe()` with a derived
  topology description, a generic `host` and resolved `evidenceSources`.
- **BuildWorld** (`apps/web`): the BUILDAPP-00 editor plus a Topology section
  in the inspector (physical extents, junction resolution, ring closure),
  ring / junction rows in the scene tree, a **model** selector (*Demo
  house* / *Dom w marcówkach (GE)*) that replaces the model in the same
  store, host links and cited evidence sources with locator in the
  inspector. The viewport, adapter, store and generic packages never import
  the reference package (architecture tests).

- **Mobile scene bundle** (`packages/mobile-scene`, BUILDAPP-01M): a
  separately versioned derived format,
  `buildapp.mobile-scene-bundle` **1.0.0** — the compiler's `CompiledScene`
  re-encoded (triangles flattened losslessly, every mesh keeping its
  `objectId` / `objectKind` / `part` / `levelId` / `solidId` / host / opening /
  structural / material tags) plus the storey list, per-object inspector
  metadata already formatted as `label: value` rows, relationships, evidence
  and materials. Deterministic and content-addressed (sha256 of canonical
  JSON): the same model always writes the same bytes, and collection or export
  order cannot reach the hash. `npm run mobile:export-scenes` writes the
  Marcówki and demo bundles into the Android app's assets. It is DERIVED data
  — the CanonicalBuildingModel remains the source of truth, and
  `packages/mobile-scene/test/parity.test.ts` holds the bundle to the
  compiler's output triangle by triangle for both scenes.
- **Android model preview** (`apps/android`, BUILDAPP-01M):
  `BuildPlan Model Preview`, application id `com.buildplan.preview` (distinct
  from the owner's older `com.buildplan.app`), Kotlin + Jetpack Compose +
  Material 3 + Google Filament 1.75.1, minSdk 26 / targetSdk 35, no
  permissions, fully offline, no account, no database. It renders the exported
  bundle natively: one Filament entity per semantic object (so `View.pick()`
  resolves straight to an `objectId`), Construction and Clay styles with the
  same palette the web viewer uses, translucent glazing, a technical grid, sun
  and spherical-harmonic ambient light, SSAO and shadows. Orbit / pinch-zoom /
  two-finger pan / tap-to-select / double-tap-to-isolate, all with button
  alternatives; visibility modes All, Roof off, Ground, Attic, Cutaway,
  Isolate, Show all, implemented by adding and removing entities (hidden
  geometry is therefore unpickable, and nothing is recompiled); 11 camera
  presets with truly orthographic elevations and plans, Frame selection and
  Reset; a bottom-sheet inspector. Exactly one coordinate conversion
  (`scene/ModelFrame.kt`: mirror z, re-wind each triangle a, c, b), guarded by
  an architecture test. 89 Kotlin unit tests run on the JVM against the real
  shipped bundles, with no GPU. `docs/ANDROID_MODEL_PREVIEW.md`.

- **Source analyzer, layers 1 and 2** (STAGE BUILDAPP-02): six new packages
  that read a project's published sources and record what was SEEN in them.
  Nothing in them produces a Building DSL command, a mesh or a metre.
  - **`packages/source-common`** — canonical JSON, a pure SHA-256, deterministic
    content-addressed ids, normalized 2D geometry. No Node, no DOM.
  - **`packages/source-cv`** — deterministic computer vision over decoded
    rasters: ink and gradient masks, connected components, runs, axis-aligned
    and Hough segments with total-least-squares angle refinement, parallel
    families, rectangles, profiles, silhouettes, slope histograms. 57 tests on
    synthetic pictures with exact expected answers.
  - **`packages/source-package`** — `buildapp.source-package` **1.0.0**: the one
    authoritative acquisition path. Safe fetching (HTTPS only, every resolved
    address classified, redirects re-validated per hop, bounded and anonymous),
    publisher adapters, decoding FROM THE BYTES, variant grouping and selection
    on measured pixels, five independent role dimensions each separately
    UNKNOWN-able, published figures, recorded failures, content hash, offline
    replay from a byte cache. `docs/SOURCE_PACKAGE.md`.
  - **`packages/source-observations`** — `buildapp.source-observation-graph`
    **1.0.0**: coordinate frames per asset variant, observations with pixel and
    derived normalized geometry, separate confidence and positional uncertainty,
    alternatives, relations (depth, topology, direction, cross-view identity),
    conflicts that are never averaged, named gaps, order-independent content
    hash, and a validator that refuses a graph whose coordinates, frames,
    relations, tolerances or ids do not hold together.
    `docs/SOURCE_OBSERVATION_GRAPH.md`.
  - **`packages/source-vision`** — a provider-neutral `VisionReasoner`, narrow
    schema-constrained tasks whose JSON Schema is generated from the observation
    vocabulary, twelve named rejection codes, and three providers: a live
    Anthropic adapter (forced tool use, temperature 0, no prose fallback), a
    recorded-fixture replayer keyed by the bytes it describes, and a null
    provider that admits there is none. No secret in the repository.
    `docs/VISION_REASONER.md`.
  - **`packages/source-analyzer`** — extractors for elevations, plans, sections
    and renders; **depth reasoning** that promotes a band to a
    `LINEAR_VOLUME_CANDIDATE` only on a cue implying a third dimension
    (shadow, visible end face, occlusion break, return face) and records a band
    with only a change of tone as a `SURFACE_REGION`; a **stair reader** that
    reads a run of tread lines, its flights, its winders and its direction mark
    and never infers a staircase from the size of a shaft; cross-view relations;
    and self-contained SVG debug overlays.
- **CLI**: `source:acquire`, `observations:extract`, `observations:audit`,
  `observations:marcowki`. The audit exits non-zero on any validation error.
- **BuildWorld Sources / Observations panel**: a read-only surface showing a
  sealed graph — frames, observations with evidence, tolerance and alternatives,
  conflicts and named gaps. Structurally read-only (no store, no command
  imported) and it does not fetch: a graph arrives as the built-in sample or
  from a file the viewer opens.

## Test / build / browser results (STAGE BUILDAPP-01A)

| gate | result |
| --- | --- |
| `npm run typecheck` | clean (packages + web app) |
| `npm test` | 317 passed, 37 files |
| `npm run build` | clean; `apps/web/dist` ≈ 1.0 MB (three 480 KB, app 515 KB, react 12 KB, css 5 KB) |
| `npm run e2e` | 14 passed (Playwright 1.56, Chromium headless, SwiftShader WebGL) against the production build; 13 screenshots in `stage-reports/artifacts/` |
| `npm run audit:marcowki` | AUDIT PASS — 95 checks, every headline metric measured by the oracles |
| `npm run audit:marcowki:facades` | 47 registered elevation features: 36 pass, 9 explained deviations, 2 not modelled, 0 not found, worst 0.185 m |

## Test / build / browser results (STAGE BUILDAPP-01M)

Run on the final HEAD of this stage:

| gate | result |
| --- | --- |
| `npm run typecheck` | PASS |
| `npm test` | 379 passed, 40 files (317 at the stage's starting HEAD) |
| `npm run build` | PASS |
| `npm run e2e` | 14 passed (Playwright) |
| `npm run audit:marcowki` | AUDIT PASS |
| `npm run audit:marcowki:facades` | 47 features: 36 pass, 9 deviation, 2 not modelled, 0 not found; worst delta 0.185 m — unchanged from BUILDAPP-01A |
| `npm run mobile:export-scenes` | PASS; Marcówki 178 meshes / 4480 triangles / 127 objects, bundle `3998e33c…`; demo 88 / 2332 / 58, bundle `1427a5d8…` |
| `npm run android:test` | 89 Kotlin unit tests passed (JVM, no device) |
| `npm run android:assembleDebug` | PASS — arm64-v8a 12.7 MiB, universal 18.3 MiB |

APK verified with `aapt2` and `apksigner`: `com.buildplan.preview`
`0.1.0-preview` (versionCode 1), minSdk 26 / targetSdk 35, OpenGL ES 3.0,
arm64-v8a, debug-signed, scene and material assets bundled, no INTERNET
permission. arm64 SHA-256
`8bc00dcc54684373e2499378c8368adbbd089cbcbcb395667715e06a01e8bc31`.

No emulator or device was available (no `/dev/kvm`, no nested virtualisation),
so there are no Android screenshots and the GPU render path is unverified by
execution. See `stage-reports/STAGE_BUILDAPP_01M.md`.

- **Metric evidence and the reconstruction solver** (STAGE BUILDAPP-03): four
  new packages that turn what was SEEN into a building candidate, and one that
  renders the fixtures they are held to.
  - **`packages/source-metrics`** — `buildapp.metric-evidence-set` **1.0.0**: a
    real numeric OCR (skeleton matching after Zhang–Suen thinning,
    aspect-preserving resampling, gap-maximising de-skew, three page
    orientations with a page-wide vote, per-glyph runners-up and a separate
    *decidedness*), dimension chains solved as a discrete partition by dynamic
    programming against one sheet-wide scale voted in pixels, a ladder of level
    datums fitted as one straight line, and axis-aligned affine registration
    with robust seeded fitting and reported outliers. Sealed against the source
    package's bytes AND the observation graph's content.
  - **`packages/reconstruction`** — `buildapp.structural-layout-hypothesis-set`
    **1.0.0** (BUILDAPP-03R): what the building is MADE OF — storeys, footprint
    regions, masses, attachments, recesses, one roof system per mass, facade
    planes, alternatives, conflicts, named holes and a gate — settled and sealed
    before a wall exists, from a plan decomposition that reads wall bands,
    strikes grid lines on chains and band axes, floods CELLS rather than pixels,
    and treats a hole between two pieces of one wall as the door it is. Then
    `buildapp.primitive-hypothesis-set` **1.0.0**
    and `buildapp.reconstruction-candidate` **1.1.0**: hypotheses with an
    explicit basis per parameter (MEASURED / DERIVED / SCALED / CROSS_VIEW /
    ASSUMED), five-stage fusion that accounts for every sighting it drops,
    HARD / SOFT / UNRESOLVED constraint classes that are never mixed,
    contradictions reported rather than averaged, a deterministic solver with a
    per-step trace, a sealed candidate carrying four input hashes and a
    Building DSL program that replays to its model byte for byte, a
    non-iterative projection audit, and post-seal evaluation reporting
    geometric accuracy and evidence-supported completeness separately.
  - **`packages/synthetic-drawings`** — complete synthetic sheets (plan, four
    elevations, section) for a house that exists only in the fixture, in its
    own typeface, encoded to real PNG bytes by a dependency-free encoder.
  - **`packages/candidates`** — sealed candidates as data; BuildWorld and the
    mobile exporter both load by replaying the program, never by re-solving.
  - `docs/METRIC_EVIDENCE.md`, `docs/PRIMITIVE_RECONSTRUCTION.md`,
    `docs/RECONSTRUCTION_SOLVER.md`, `docs/STRUCTURAL_LAYOUT.md`,
    `docs/OPENINGS_AND_SOLIDS.md`.
  - **`tests/benchmark`** (BUILDAPP-03R) — evaluation as its own workspace. It
    may know which building the sealed candidate is of, because it runs only on
    sealed artefacts and nothing in the production path may import it.

## Where the reconstruction stands (STAGE BUILDAPP-03R)

BUILDAPP-03 produced one slab 12.05 × 14.905 m, one wall ring reused on both
levels, one gable over the whole rectangle at 28.563799°, eight openings and
twenty-four facade strips. BUILDAPP-03R rebuilt structural inference from the
source evidence rather than repairing that box, and the Marcówki candidate is
now:

| | BUILDAPP-03 | BUILDAPP-03R |
| --- | --- | --- |
| bodies | one 12.05 × 14.91 m slab | **two**: 7.90 × 12.61 m main body, 4.15 × 7.51 m attached garage |
| storeys | one ring on both levels | storey 0 over both bodies, storey 1 over the house alone |
| roofs | one gable over the bounding box at 28.563799° | **two**: a 40° gable over the house on the publisher's own specification, a flat roof over the garage as a stated convention |
| openings | 8 | 13, with **12 of the 12** major facade openings recovered (median centre error 0.161 m, height 0.100 m) |
| facade solids | 24 | **2** |
| gate | — | `STRUCTURAL_LAYOUT_ACCEPTED` |

`stage-reports/STAGE_BUILDAPP_03R.md` carries the full report, the §22
benchmark table, the fourteen mutations and the known limitations.

## Where the measuring stands (STAGE BUILDAPP-03R1)

03R left a 0.329 m median error on the reference project's opening widths
that it could not account for. 03R1 built `packages/image-metrology` and
found it: the ink-silhouette extractor had traced all four of that project's
elevations as the ENTIRE IMAGE, 1279 × 596 px, because on a photo-realistic
render it traces the lawn, the trees and the sky along with the house. The
ridge is 485 px tall in a 596 px image, so every height read off those
drawings came out 23% short — invisible, because a silhouette that is wrong
is still a silhouette.

| | 03R | 03R1 |
| --- | --- | --- |
| elevation outline surplus over the bodies beneath it | 4.98, 5.01, 4.45, 4.42 m | **0.00, 0.00, 1.91, 1.53 m** |
| major facade openings recovered | 12 / 12 | 12 / 12 |
| median centre error | 0.161 m | **0.133 m** |
| median width error | 0.329 m | **0.066 m** |
| median height error | 0.100 m | 0.100 m |

Three things it now measures rather than assumes: where a wall actually
stops, by finding the reveal in the drawing instead of where a thickness
test gave up; which way round an elevation reads, from the drawing's own top
edge rather than from a traversal convention that is the wrong way round for
this project; and whether an "elevation" is a line drawing or a render,
which decides how much a single reading of it is worth. On a render a height
is taken only where two independent readings agree, and otherwise the
opening's height is declared unmeasured and named as a hole.

`stage-reports/STAGE_BUILDAPP_03R1_IMAGE_METROLOGY.md` carries the full
report, the per-opening table, the four registered elevations proved from
content, §21's twelve wrong-boundary mutations, three approaches that look
right and are wrong, and what the stage did not do.

## Where the analyzer stands (STAGE BUILDAPP-03X)

03R1 measured the facades and still shipped a candidate with no recesses, no
interior, a roof stopping short of the zones, no stair and heights from
conventions. 03X sealed a source truth v2 first (`research/marcowki-v2/`,
138 items, never imported by production code), audited where each family's
evidence was lost (`docs/ANALYZER_FORENSIC_AUDIT.md`, eleven facts with
file and line), and refounded the analyzer as `packages/reconstruction/src/v2/`
(`npm run reconstruct:v2:marcowki`). Both candidates stay sealed side by side
in `packages/candidates` (`marcowki-auto`, `marcowki-auto-v2`) and both are
selectable on the web and on Android.

| | 03R1 Auto | 03X Auto v2 |
| --- | --- | --- |
| frame | z mirrored against the sheet (z = 0 at the rear wall) | z from the front outer plane, the mirror against 03R stated once |
| roof | over the walled body (12.61 m) | over the zones (z 0..14.60), `coversZones` with its reason |
| recesses / returns | none | four recess readings, eight return walls, terraces on the recess floors |
| interior | none | 31 partitions, 9 doors, 12 rooms, chimney blocks |
| stair | none | U-stair 5+7+5 = 17 risers over 3.06 m, two quarter landings, emitted as FLIGHTS |
| opening heights | conventions | printed callouts on all eleven facade openings (a ring reader with candidate readings resolved by plan gaps and elevations); two heights flagged ambiguous |
| raked heads | none | the three gable windows, from the printed height and the roof soffit |
| roof details | flat garage roof by convention | garage slab and parapet from the section, two chimneys, three rooflights |
| facade | 2 solids | verges, fascias, railings, the portal head, three assemblies |
| cameras | none | three of four perspectives solved and sealed |
| verification | NOT_CHECKED on every silhouette | 28 source-view residuals; a bounded repair that applied nothing and refused nine changes with reasons |
| evidence accounting | none | a ledger over every observation, metric reading, page fact and room; a feature graph with quality L0/L1/L2 |

Evaluated per item against the sealed truth with the truth's own tolerances
and no aggregate score (`stage-reports/artifacts/analyzer-v2/marcowki-v2-evaluation.md`):
masses, recesses, roof, verge, portal and the stair match; openings match in
interval and width everywhere and in height wherever a callout was read
unambiguously; what is PARTIAL is named per property (opening families from
visual cues, open-plan rooms merged, room numbers mostly unread, chimney and
rooflight extents 0.1–0.2 m off, fascia ends short). Gates:
`npm run audit:analyzer-v2` (22 checks), `npm run reconstruct:no-benchmark`
(reference, truth and research physically absent), `tests/architecture/analyzer-v2.test.ts`,
the 100-stripe facade stress test, synthetic fixtures through v2. Overlays,
evaluation, lineage, ledger, quality, residuals and the repair trace are
under `stage-reports/artifacts/analyzer-v2/` and uploaded by CI.
`docs/ANALYZER_V2_ARCHITECTURE.md`, `docs/EVIDENCE_CONSUMPTION.md` and
`docs/FEATURE_IDENTITY_GRAPH.md` describe the design.

## Where the exterior stands (STAGE BUILDAPP-03Y)

The owner's review of Auto v2 named unclean joints, a balcony whose short
side did not end at the building, a railing that should turn, a weak
terrace, incomplete bands and frames, a jagged roof edge and merging
elements. 03Y traced each to its first bad stage
(`docs/MARCOWKI_AUTO_V2_EXTERIOR_FORENSIC_AUDIT.md`) and fixed it in the layer
that owns it; the result is sealed as **Marcówki (auto v3)** beside the
Auto v2 baseline, on the web and on Android.

- **Model schema 1.5.0**: `terraces`; roof `edgeMembers` (verge and fascia
  boards compiled with the roof) and `plateInset` (plates bear into their
  walls); `Railing.path` (railings that turn). The frozen candidates were
  restated without a byte of building changing (`candidates:reseal`).
- **Geometry closure audit** (`packages/geometry/src/closure.ts`): shared
  volume, faces drawn twice, cracks between members that meet, free railing
  ends, terraces off their datum — per pair, with the model's intended
  relation. `npm run audit:exterior` gates Core CI.
- **Assembly closure** in the analyzer (`packages/reconstruction/src/v2/assembly-closure.ts`):
  return snapping and stacking, balcony end conditions (WALL / CARRIES only
  where the elevation draws the band on / FREE at the plan's line / MEETS),
  turning railings, verge depth from the frame, one portal band, terraces
  with the plan's platform, and a facade graph (CONTINUES_TO, TERMINATES_AT,
  TURNS_AT, MEETS_HOST).
- **Semantic styling**: semantic groups and one controlled palette on web and
  Android, tone families read against each render's white point and carried
  through the model's materials, finish runs along the recessed walls,
  Architectural style beside Construction and Clay.

| exterior, closure audit | Auto v2 | Auto v3 |
| --- | --- | --- |
| intersections | 13 (4.30 m³) | 0 |
| exposed gaps | 7 | 0 |
| faces drawn twice | 21 (29.5 m²) | 0 |
| free railing ends | 2 (0.94 m) | 0 |

Per category against the truth set: twelve PASS, OPENINGS and
MATERIAL_READABILITY PARTIAL, none FAIL
(`stage-reports/artifacts/analyzer-v2/marcowki-exterior-closure-evaluation.md`).
The interior findings (the stair against its walls, partitions trimmed short
of undeclared junctions) are left for BUILDAPP-03Z.

## Where the in-app analyzer stands (STAGE BUILDAPP-03Y1)

There is ONE analyzer, and it now runs as a service a phone can call:

- **`@buildapp/analysis-service`** — `runAnalysis` / `runLinkAnalysis`: URL →
  SourcePackage → analyzer v2 → model → compiled scene → MobileSceneBundle,
  verified (replay, bundle round trip, closure audit) and hashed, with real
  stage progress and cancellation. The `reconstruct:v2` CLI is a thin adapter
  over it and still reproduces sealed Auto v3 byte for byte.
- **`apps/analyzer-api`** — the HTTP API of `docs/ANALYZER_API.md`: submit a
  URL, poll nine stages and a real progress value, download the result, the
  scene bytes (sha256-checked), the model and the candidate; cancel. A worker
  thread per job, a bounded queue, a time limit, a filesystem job store that
  survives restarts, rate limits, CORS, HTTPS behind a proxy, no secrets and no
  paths in any response. One container (`apps/analyzer-api/Dockerfile`), a
  Fly.io config and a CI deploy job that runs when the repository has a
  `FLY_API_TOKEN` secret.
- **Web** — the Analyze panel in BuildWorld (same contract).
- **Android** — the Analyzer screen and a verified, persistent cache of
  downloaded scenes beside the bundled ones; `INTERNET` is the one permission
  added (see the 03Y1 report).
- **Camera** — a pure gesture reducer with a pointer-set rebase: a finger
  landing or lifting moves nothing; orbit gain per viewport, not per pixel;
  clamped pinch; 1:1 pan.

The real Marcówki URL completes through the API (177 s locally, 131 s in the
CI container) and yields the sealed Auto v3 building: under the sealed label
and model id the live sources give model `894e50ba…` and the APK's exact
scene. Candidate hashes differ from the sealed one because the publisher's
page HTML changes between fetches (the drawings are byte-identical).

**Deployment is the open item**: no hosting credential exists in this
environment, so no public HTTPS analyzer service is running, and the phone
flow cannot be exercised end to end until one is (steps in
`docs/ANALYZER_API.md` → Deployment).

## Where the local analyzer stands (STAGE BUILDAPP-03Y2)

The phone no longer needs a server to analyse a link. The APK embeds the
**production analyzer** and a Node runtime to run it:

- **`apps/local-analyzer`** — `runLocalAnalysis` = `runAnalysis` with a scratch
  byte cache that is removed on every outcome; a one-job-per-process program
  (events and cancel over pipes, atomic result files); the esbuild bundle
  (`analyzer.mjs`, target node18, 1 455 782 B) built into the APK's assets at
  build time. No second solver, geometry kernel or mobile variant
  (`tests/architecture/local-analyzer.test.ts`).
- **Runtime** — nodejs-mobile **18.20.4** `libnode.so` (arm64-v8a, x86_64;
  pinned and integrity-checked by `apps/android/tools/fetch-nodejs-mobile.mjs`,
  never committed), a JNI bridge to `node::Start`, `LocalAnalyzerService` in a
  separate non-exported `:analyzer` process — one job, one process, ended when
  the job ends.
- **Two compatibility gaps, closed without touching the analyzer:**
  `AbortSignal.any` (a shim), and **no ICU** — nodejs-mobile builds Android Node
  `--with-intl=none`, which would reorder 5 357 of 50 412 Marcówki comparisons
  and seal different evidence and candidate; a text adapter generated from and
  verified against the desktop's ICU stands in (`apps/local-analyzer/src/text.ts`),
  refusing by name the text it cannot reproduce exactly.
- **Android** — "Analyzer: Local" (preferred; the service mode stays), stage
  progress, elapsed time and memory, cancel (asked, then enforced by ending the
  process), named errors, `INTERRUPTED` after a restart, the verified scene
  stored like a download and opened in the viewer by itself, and a persistent
  "Local runs on this phone" log of time, memory and scene size.

| measured | value |
| --- | --- |
| APK arm64-v8a with / without / delta | 29 911 875 / 11 911 438 / **+18 000 437 B** (runtime 17 077 722 B compressed, 49 522 248 B installed; JS 440 860 B compressed) |
| Marcówki live, Android 14 emulator (x86_64, KVM, 4 cores) | **215.5 s** and **142.1 s** (two CI runs), peak **1 788 / 1 791 MiB**; model `4a8e8ddc…`, scene `44cc19be…` — the desktop's building from byte-identical drawings |
| Marcówki live, desktop Node 22 / host Node 18.20.4 | 128.0 s, 1 641 MiB / 201.8 s, 1 583 MiB |
| fixture on the emulator | 4.7 s and 3.3 s; candidate, model, scene hashes = desktop |
| where the time and memory go | reading printed dimensions: 81 % of the time; its per-page callout render cache holds up to 1 077 MiB |
| physical phone | **PHYSICAL_DEVICE_NOT_RUN** |

Verdict **LOCAL_ANALYZER_PROOF_PARTIAL**: proven on Android x86_64; the arm64
phone run is the owner's gate (`stage-reports/STAGE_BUILDAPP_03Y2_EMBEDDED_LOCAL_ANALYZER.md`,
`docs/LOCAL_ANALYZER.md`).

## Where the generalization stands (STAGE BUILDAPP-03Y2G)

The owner's second project, *Dom w rarytasach 5 (G2E)*, failed on the phone as
a bare `ANALYSIS_FAILED`. This stage made failures say why, and made the plan
reader generic enough for a second house:

- **First bad inference:** the plan's sheet scale. Consistent OCR misreadings
  voted 8.51 cm/px, against a true 2.75. A plan scale must now make its walls a
  thickness a wall can have (0.15–0.8 m). Otherwise it is replaced by one that
  three numbers on two chains state, or the plan carries no scale.
- **Wide openings** (3.2–8 m) are weighed on drawn infill, callouts, corners and
  what lies behind them, not on width. **Bays** (a projecting garage, a carport)
  are shut only by what is drawn across their mouth. Strict and
  continuity enclosure hypotheses are both recorded. There is no rectangle
  fallback. The layout gate's verdicts now stop a run (`PLAN_LAYOUT_REJECTED`).
- **Failures are typed.** The public code is `RECONSTRUCTION_FAILED`, and each
  failure carries a `reasonCode` (PLAN_* / VIEW_* / MODEL_EMISSION_FAILED /
  VERIFY_* / INTERNAL_ERROR), a stage, a substage, a title and counts. An
  `AnalysisTrace` is written for every outcome. On a failure, a diagnostics
  bundle with a plan overlay is written.
- **The Android failure card** shows the title, Stopped at, Code and counts,
  with Copy code, Show details, Share diagnostics and Retry. It keeps at most 5
  bundles, with no source images. Local protocol 2.
- **Rarytasy on desktop:** completes with a house (17.21 × 8.48 m, gable,
  chimney) and an attached flat-roofed double garage, 14 openings. The sealed
  replay gives the same hashes. Marcówki's model is unchanged.
- **CI:**
  - `second-house-generalization` runs the live URL, replays it and the
    pre-fix evidence, and checks Node 18 parity.
  - The emulator runs both projects live.
  - `preview-latest` publishes `BuildPlan-Preview-arm64.apk` as a direct asset.

The owner's arm64 phone decides the gate (the report's OWNER PHONE CHECKLIST).
Two houses from one publisher are not a claim of general support.

## Where the architectural language stands (STAGE BUILDAPP-03G)

BuildApp describes buildings in a general language rather than one house type
per project (`docs/ARCHITECTURAL_LANGUAGE.md`,
`packages/architecture`):

- **Vocabulary:** 34 primitive types, 13 assembly kinds, 15 relationship kinds
  and an UNKNOWN assembly that keeps its evidence, extent, observed pieces,
  alternatives and reason. Roofs are plane graphs (ridges, hips, valleys,
  steps, eaves, verges); dormers, parapets, canopies, carports, pergolas,
  balconies, loggias, terraces, entrances and exterior steps are assemblies
  over primitives, validated and checked by the closure audit.
- **Capability registry:** 21 capabilities, 18 SUPPORTED and 3 PARTIAL as
  representation; recognition is ANALYZER_V2 for 4 (as legacy objects),
  SYNTHETIC_PIPELINE for 11, NONE for 6.
- **Hypothesis pipeline:** SemanticProposals from any detector →
  hypotheses → fusion by capability requirements and exclusions → topology
  → metric solve by source authority → Building DSL. Proven on synthetic
  evidence only; one visual line never becomes a dormer, and ambiguity stays
  UNKNOWN.
- **Evidence:** 17 synthetic diversity fixtures (validation, replay, round
  trip, compile, closure: all clean), roof and assembly graphs for every
  fixture and for both regression houses, BuildWorld category filters, the
  Android parser on fixture bundles. CI publishes `architectural-assemblies`.

Next for this line of work: the analyzer emitting proposals for roof planes
and parapets on the two regression houses (the 03G report's NEXT STEP).

## Test / build / browser results (STAGE BUILDAPP-03)

Run on the final HEAD of this stage:

| gate | result |
| --- | --- |
| `npm run typecheck` | PASS (packages + web app) |
| `npm test` | **790 passed, 68 files** (737 at the stage's starting HEAD) |
| `npm run build` | PASS |
| `npm run e2e` | **21 passed** — 18 existing plus 3 for the reconstruction candidate |
| `npm run android:test` | PASS |
| `npm run android:assembleDebug` | BUILD SUCCESSFUL; preview APK refreshed |
| `npm run reconstruct:no-reference` | candidate produced with `packages/reference-marcowki` absent from the tree |

Marcówki observation benchmark (`npm run observations:marcowki`): package
`src-m2fa281446a8ca-c0499d9df3` (20 assets, 10 published figures, 18 rooms),
graph `obsgraph-src-m2fa281446a8ca-c0499d9df3-0dff45f229` — 18 frames, 888
observations, 461 relations, 81 named gaps, **138 LINEAR_VOLUME_CANDIDATEs**
carrying a depth cue against 67 bands that carry none. Artifacts, overlays and
the finding-by-finding comparison with the reference model are in
`stage-reports/artifacts/source-observations/`. **LIVE_PROVIDER_NOT_RUN** — no
`ANTHROPIC_API_KEY` in this environment, and `--live` refuses rather than
pretending.

## Where the unified presentation stands (STAGE BUILDPLAN-INTEGRATION-003A)

First convergence stage of BuildApp and BuildPlan-PC-Legacy: BuildApp's
analyzer and canonical model, drawn with the donor viewer's generic
presentation work. On branch `integration/unified-buildplan-presentation-v1`,
not merged.

- **Modes.** The Android viewer's tool row has **Mode: MODEL / CLAY / LINE**.
  MODEL is the previous presentation, unchanged, with its Style menu. CLAY is a
  clay study (monochrome value ladder, shadows, SSAO, structural feature edges,
  roof tiles, neutral glass); LINE a line study (flat surfaces, every opaque
  edge, no shadows). A mode switch is parameter writes and entity add/remove
  only; it never re-derives or re-uploads.
- **Derived, not canonical.** `presentation/ScenePresentation.of(scene)` builds
  feature edges (`FeatureEdges`: T-junction splitting, coplanar-seam removal,
  cross-object shared seams, per-class batching) and the roof covering
  (`RoofCover`: planes found in the compiled triangles, holes respected,
  chimney/rooflight blockers, one batch per roof) once per model upload. The
  bundle, the model and the compiler are untouched; tests hold the assets,
  the parsed bundle and the uploaded buffers byte-identical across every mode.
- **Glass** has its own renderable per object, so CLAY and LINE glazing
  neither casts nor receives shadows; it is a neutral premultiplied sheet.
- **Presets.** *Fit model* (fits the narrower screen side) and *Isometric*,
  from the model's bounds only.
- **Evidence.** `stage-reports/artifacts/integration-003a/`: the BuildApp
  Marcówki candidate (auto v3) and the second house (live run, model
  `88c514f5…`) in the three modes, as a JVM raster of the uploaded buffers.
- **Cost.** Whole-model view of auto v3: 119 renderables before; MODEL 133
  (glazing split), CLAY 138, LINE 140. The covering adds ≈20–28 k triangles in
  CLAY only; edges and tiles add about 1 MB of buffers per model.
- **Guards.** `tests/architecture/presentation.test.ts` fails on a project
  name, a donor reference coordinate, a benchmark dimension, a donor class or
  package, or a runtime material compiler in the ported code.
- **Tests.** Android 309 cases, 0 failures; `npm test` 1 458 passed with one
  failure that is pre-existing in this container (`apps/analyzer-api` worker,
  ECONNRESET — identical on the base commit, passes alone).

## Known limitations

- Each wall end belongs to at most one junction; three walls meeting at a
  point are a CORNER plus a BUTT/T. Corner ownership is always one wall (no
  mitre record).
- Moving or lengthening a ring wall on its own is refused (its corners would
  gap) and removing a corner junction alone is refused (the walls would
  overlap): topology-aware plan editing (move a corner, move a wall with its
  neighbours) is not implemented; edits are re-creation or thickness /
  height / opening / owner changes, which re-resolve.
- Undeclared overlap detection uses each wall's nominal height range and
  physical plan footprint; roofs, slabs and other elements are not part of it
  (the demo's chimney/roof penetration remains the stated exception in the
  geometry overlap test).
- Roof openings are cut over a plan rectangle on one slope of a gable,
  VERTICAL or NORMAL_TO_ROOF; there is no clearance between a rooflight unit
  and its cut (ledger `rooflight-clearance`). Multi-leaf openings require
  parallel leaves on the same level. Roofs: axis-aligned rectangular gable
  and flat only. Stairs have flights, winders and landings but no
  balustrade, and a slab hole has no upstand along its edge. Surface regions
  are wall-local rectangles on one face (not polygons, not on slabs or
  roofs). Rooms are floor markers. Constraints recorded, not solved.
  Inspector-driven editing only. The model frame is left-handed as specified
  and mirrored by the viewer.
- **Local analyzer (BUILDAPP-03Y2):** executed on an Android emulator
  (x86_64) in CI, never on arm64 or a phone; peak 1.6–1.8 GB for Marcówki;
  +18 MB APK / +51 MB installed; no foreground service (a long run left in the
  background may be ended and is then reported INTERRUPTED); compared text
  outside the verified repertoire (curly quotes, `…`, `ß`, Greek, CJK) is refused
  as `TEXT_NOT_SUPPORTED_ON_DEVICE`; armeabi-v7a has no runtime.
- The Android preview (BUILDAPP-01M) was **never executed on a device or an
  emulator**: the build container has no `/dev/kvm` and no nested
  virtualisation, so no Android screenshots exist and the GPU path — shader
  compilation, the Filament render loop on a real surface, the on-screen
  result — is unverified by execution. Everything not requiring a GPU was
  tested (89 Kotlin unit tests over the real bundles, plus structural
  verification of the built APK with `aapt2` and `apksigner`). The owner's
  first launch is the first real test of the render path. The preview is also
  read-only (since BUILDPLAN-INTEGRATION-003A it has CLAY and LINE study
  modes, equally unseen on a GPU here), and does not recompute the bundle hash
  on the phone (that would be a second canonical-JSON implementation in
  Kotlin); it validates structural self-consistency and the shipped index
  instead.
- The Marcówki reference carries its unresolved source evidence in
  `packages/reference-marcowki/src/ledger.ts` (33 entries: the eave datum
  contradiction, the stair's winder count, the entrance panel split, balcony
  and railing heights read off elevations, the garage parapet, the verge
  band and chimney shafts not modelled, and the drift between the two
  published revisions). ARCHON publishes the project in more than one
  revision; `docs/MARCOWKI_SOURCE_REVISION_POLICY.md` states which one the
  reference follows and why, and no published aggregate is allowed to move a
  dimension.
- **Source analyzer (BUILDAPP-02).** No live vision call has been made (no
  credentials). The published Marcówki plans are 853 px for a 12 m house, so a
  0.27 m stair going is about 9 px while terrain hatch and paving sit at 4 px;
  at that separation a flight cannot be told from a fill pattern, so no
  staircase is read from them and the candidates are recorded with the reason
  each was rejected. No side returns were found on the real loggia (18 named
  gaps say which sides). *(BUILDAPP-03 added the OCR: dimension chains and
  level datums are now valued, and the stair is still refused — see below.)* Openings over-detect on rendered elevations, where
  vertical cladding produces real closed rectangles. The site plan has no
  extractor. Renders are analysed with elevation extractors and their
  measurements corroborate rather than measure. The byte cache is not committed,
  so re-running the benchmark needs one `source:acquire` first.


## Android viewer (STAGE BUILDAPP-03M-FIX)

The phone viewer showed the automatic candidate as a bare roof: the viewport's
frame callback captured the scene open when it was installed, so after
switching models it resolved viewer state against the PREVIOUS building.
Visibility answers with object ids, and the two buildings share exactly one
name (`roof-main`), so one entity reached the Filament scene and no layer mode
could reveal the rest. The renderer now owns the scene it uploaded —
`setState` takes only viewer state — and the visible set is intersected with
the objects that actually carry geometry. Nothing in the reconstruction, the
bundles or the compiled geometry was changed: the candidate's geometry was
verified correct at every step before the GPU, including its winding. Twelve
regression assertions run against the real committed candidate bundle, and an
architecture test fails if the per-frame scene argument ever comes back.

## Known gaps and honest limits (STAGE BUILDAPP-03)

- **The automatic candidate is not final and is not claimed to be.** It gets
  the footprint width and the ridge height exactly, the depth to 2.1 %, and 3
  of the reference's 23 openings. Geometric accuracy 56.3 %,
  evidence-supported completeness 54.3 % — reported separately, never combined.
- **The stair is REFUSED.** One stair symbol was observed and nothing fixes a
  going, a rise, a width or a landing. There is no stair in the candidate and
  the refusal is in the artefact with its reason. The hand-built reference
  stair was not consulted and not copied.
- **The roof is one gable over the whole footprint.** The sources show a more
  complex roof; the derived 28.6° is the pitch that puts the ridge at the
  height the section states, over the span the solver assumed.
- **Facade members have no measured depth.** A view that can see depth says
  they stand proud; nothing says how far. Each is built square in section and
  named as a hole.
- **63 observed openings are unexplained** by the candidate, and 8 detections
  that did not fit the wall they were measured against were refused rather than
  forced.
- **No live vision call has been made** in this stage either: `LIVE_PROVIDER_NOT_RUN`.

## Where the product shell and progress stand (STAGE BUILDPLAN-INTEGRATION-003C)

- **Product workspace** (`apps/android/.../ui/`, direction "The Folding Rule", `apps/android/PRODUCT.md`, `DESIGN.md`): five places (Dom, 3D, Etapy, Koszty, Dokumenty) with a bottom bar upright and a navigation rail when short or wide.
  - **Dom**: the house drawn in ink from the model, the one figure "Postęp wg etapów", the rule, the current stage, the task and the record's date, one "Otwórz w 3D"; two panes on a wide window.
  - **3D**: the model full-screen under one glass layer (top strip, labelled tool rail, the timeline); the house framed by its box inside the free area; the folding rule scrubs 17 stages + the design ("Podgląd: …", "Wróć do teraz") without uploads or camera moves; a Polish inspector (sheet, or side panel on a phone on its side).
  - **Etapy**: the progress editor over `ProgressSession` / `ProgressStore` (one stage in progress, "Oznacz N wcześniejszych etapów…", task ≤ 200 characters, refusals said).
  - **Koszty / Dokumenty**: honest "Jeszcze niedostępne".
  - **Analyzer**: link first, Polish stages, "Model gotowy" / "… z ograniczeniami", failures said by cause; the screen stays on while the phone analyses.
- **Construction progress** (`progress/`): `ConstructionProgressState` (17 stages, one current, no cascading edits), `HouseId` = canonical model id, % by stages rounded down, atomic versioned `ProgressStore` (corrupt records set aside and said, newer schemas never overwritten), `StageProjection` (data-driven kind/group → stage), `ConstructionTimeline`; the timeline never writes progress.
- **3D P0** (blank screen): the dock's fade laid out with `fillMaxHeight()` covered the model; fixed in `6e1dcf8`. `ModelEntryDeviceTest` (the 3D gate) gates the owner APK.
- **Device gates** (CI, emulator API 34, ANGLE): `ModelEntryDeviceTest`, `ProductFlowDeviceTest` (font 1.0 / 1.3), `AdaptiveLayoutDeviceTest`, `ReleaseCandidateDeviceTest` (lifecycle, unhappy paths, collisions), `VerticalSliceDeviceTest` (Marcówki and Rarytasy analysed through the app); `tools/run-ui-evidence.sh` + `tools/validate-ui-evidence.mjs` fail the job on a missing or invalid capture.
- **Impeccable** (`.claude/skills/impeccable`, vendored): critique snapshots in `apps/android/.impeccable/critique/`; the cycle 2 / 3 audits in `stage-reports/artifacts/integration-003c/impeccable/`.
- **Open for the OWNER:** visual acceptance on the phone; analysis as a foreground service; the darker 3D backdrop; milestones on the rule; the rule on Dom as a rewind gesture. **Next analyzer stage:** keep the unresolved items with a download and say them in Polish.

## Where the house-first product, the adaptive analyzer and Kosaćce stand (STAGE BUILDPLAN-INTEGRATION-004A)

Report: `stage-reports/STAGE_BUILDPLAN_INTEGRATION_004A_HOUSE_FIRST_ADAPTIVE_ANALYZER.md`.

- **HOUSE-FIRST PRODUCT — TECHNICAL_PASS / OWNER_VISUAL_ACCEPTANCE_PENDING.** The house workspace is the root
  whenever a house exists (`ui/AppShell.kt`, `ui/HouseWorkspace.kt`,
  `ui/HouseSheets.kt`, `ui/ShellState.kt`): the 3D house full screen, a
  compact top context with the house menu and a status row only when
  there is something to say, the labelled tool rail, the construction rail
  whose header opens the stage sheet, one contextual sheet at a time (the
  inspector; the house menu, the stages, the source as modal sheets). The
  five places, the bottom bar, the rail and the empty Koszty / Dokumenty
  pages are gone; Koszty is a named boundary row in the house menu; the
  analyzer is a task that returns to the same house and camera; a finished
  analysis opens by itself only with no house open. No-house state:
  "Dodaj dom z linku". Device gates rewritten (ProductFlow, Adaptive,
  ReleaseCandidate, VerticalSlice, ModelEntry, NoHouse, GenericSource).
  Three audit cycles (baseline critique 24/40 → cycle 1 29/40 → cycle 2 → cycle 3 release candidate: the inspector solid to the finger, the landscape pane clear of the timeline, the open house remembered). Technical PASS on the final build's device evidence (report §V); what the OWNER has to see for themselves is the checklist in §AB.
- **ADAPTIVE SOURCE — PASS (router, generic reader, security) — the alternate Marcówki page is read and refused at reconstruction on evidence (PARTIAL for that one page, as the brief allows).** URL safety (`security.ts`, `net.ts`) is
  split from publisher recognition (`router.ts`); the specialist ARCHON
  reader stays preferred; the generic project-page reader
  (`adapters/generic/`) reads any publisher deterministically and answers
  SOURCE_NOT_PROJECT / NO_DRAWINGS / SOURCE_INCOMPLETE /
  SOURCE_REQUIRES_RENDERING honestly; the alternate Marcówki page is read
  (14 assets, 9 facts, 18 rooms) and refused at reconstruction on its
  550×550 plans (PLAN_LAYOUT_REJECTED), never by hostname; cross-source
  comparison with ARCHON: SOURCE_PARTIAL_EQUIVALENT. SSRF protections
  unchanged plus a per-hop port check. Kept honest: the generic reader is precision before reach (a page that lacks readable drawings ends in a typed refusal with the reason under "Szczegóły analizy", never a guessed house); no LLM, no browser, no API key.
- **KOSAĆCE — PASS.** The generic wall topology planner
  (`reconstruction/src/v2/wall-topology.ts`) runs before DSL emission;
  Kosaćce completes (3 masses, 13 openings, 169 commands, model
  `5b5ffcf1…`, scene `50217b85…`, the same on Node 18 without ICU);
  `WALLS_OVERLAP` stays strict; Marcówki and Rarytasy models byte-identical;
  sealed evidence and a third-house CI job. Kosaćce's printed values stay evaluation-only (in tests, never in production code); the planner is a generic decision between observed partition runs and the DSL, verified on 17 synthetic cases including genuine-overlap negatives that still fail.
- **Open for the OWNER:** visual acceptance of the house-first workspace on
  the phone; the questions in the 004A report's OWNER checklist.

## Where the analyzer's generalization stands (STAGE BUILDPLAN-ANALYZER-005A)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005A_GENERALIZATION_COUNCIL.md`. Evidence:
`stage-reports/artifacts/analyzer-005a/`. `PRE_HOLDOUT_SHA = 56ca1e3a5bd68c72f3dc1fab6ebade426bcc8ac8`.

- **ANALYZER GENERALIZATION ARCHITECTURE — PARTIAL.**
  - **Built.**
    - A seven-reviewer Council audited production before any code, with ten deliverables and a binding
      decision.
    - A post-implementation Council reviewed the result.
    - **Logical source identity** (`source-package`) is invariant to tracking queries, order, fragment,
      trailing slash, host case, canonical link and redirect.
    - A **bounded plan resolver** (`reconstruction/src/plan-resolution.ts`, 1.2.0) weighs copy, extent, scale,
      merge, face and mouth readings. It completes only on AGREES, NEAR+1 or UNKNOWN+2, and the only honest
      corroborations are isotropy and cross-copy agreement. A published figure that refused the first reading
      may veto but not also choose, and anything else is `PLAN_RESOLUTION_INCONCLUSIVE`, by name.
    - **Severity-typed warnings.**
    - A **derived no-development-house guard**, which the two sealed blind houses extend.
  - **Why PARTIAL.** The resolver weighs readings of one set of metric evidence. The scale vote, the text
    orientation and the plan extent below it are still single winners, and both blind houses failed there.
    - The Council named two of them before any code: root assumption 2, "the extent is the widest read chain",
      and root assumption 3, "one pooled scale, with losing readings rewritten to agree".
    - The stage worked around them in the resolver instead of removing them.
  - **Residual debt.** Ten named items are in report §AD. One of them is that after a structural stop the
    figure still chooses: 8 of 216 decoy cells.
- **OWNER DEVELOPMENT CASES — PARTIAL.**
  - **Achieved.**
    - Tracked Kosaćce equals clean Kosaćce (package id, content hash, candidate, model `5b5ffcf1…`, scene
      `50217b85…`).
    - Rarytasy e-OZE completes: resolved at 116.7 m² (−4.4 %), model `b50b6e59…`.
    - Marcówki (`6152770f…`) and G2E (`8fa4a25b…`) are unchanged.
  - **Open.**
    - The phone's single-copy Kosaćce case is refused as `PLAN_RESOLUTION_INCONCLUSIVE`, and why the phone
      received one copy of four is still unexplained. The acquisition now names every lost address.
    - e-OZE is resolved on the figure alone, with no witness, so it is LIMITING and would not pass the holdout
      predicate.
- **TRUE PROGRESS TELEMETRY — PASS.**
  - **What exists.**
    - A write-only checkpoint that ticks at every long loop.
    - A heartbeat and IO_WAIT.
    - Per-phase performance records.
    - The phone's program, protocol 3, cancels mid-computation.
    - The phone's card shows the phase, the real count, the substep, the step's duration and the last
      activity, and tells slow ("Nadal analizuję…") from unresponsive ("Brak odpowiedzi…").
  - **The numbers.** The longest silence went from 144–175 s to 2.1–3.7 s on the known set, and was 2.1–2.2 s on
    the blind runs. Peak memory is halved (1.8–2.2 GB → 0.75–0.92 GB); the metric pass is 17–29 % slower, for the
    bounded render cache, measured by an A/B.
  - **Still to confirm:** seeing it on the OWNER's phone.
- **BLIND ARCHON HOLDOUT 1 — ALGORITHMIC_FAIL.** `projekt-dom-w-jablonkach-22-mb0e2566e7cb18`:
  `PLAN_LAYOUT_REJECTED`, 46.49 of 99.4 m². 71 readings were weighed, all `WRONG`, and the resolver was
  `INCONCLUSIVE`.
  - **The drawing is adequate:** walls 20 px, glyphs 59 px, no plan lost.
  - **The first bad decision:** the rotated "900" was read as "006", then rewritten by the chain solver as
    "806" to fit the interior spans' scale, which it then anchored. The result was 1.88 cm/px, against the
    2.11 cm/px of the printed 1100 and 900.
- **BLIND ARCHON HOLDOUT 2 — ALGORITHMIC_FAIL.** `projekt-willa-miranda-11-g2-m49324d69ef143`:
  `PLAN_LAYOUT_REJECTED`, 0.55 of 169.9 m². 11 readings were weighed, all `WRONG`, the best at 101–104 m².
  - **The drawing is adequate:** walls 12 px, glyphs 48 px, no plan lost.
  - **The scale is right.** The first bad decision is the depth: the overall vertical chain 245 / 920 / 245 =
    1410 was read upside down ("0111", "036", "502", "535"), so an interior 2.5 m chain became the plan's
    extent, unmarked as weak.
- **Both holdouts ran once, on the frozen code, and nothing was patched.** Each verdict is its own, never
  averaged. Both families are now development cases.
- **OWNER APK.**
  - `owner-preview-latest`, from run 98 at `226f9ce`, whose analyzer code is the frozen code.
  - arm64-v8a only, versionCode 1098, `0.98.0-preview`.
  - SHA-256 `f27833554c41b5e75a1ff43a8a001b259f5779f9559e46d172057d7c9c86f9af`.
  - Each of these was verified from the downloaded file.
- **Open for the OWNER.** The progress card and the result warnings on the phone, following the checklist in
  report §AC.

## Where metric truth stands (STAGE BUILDPLAN-ANALYZER-005B)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005B_DIMENSION_EVIDENCE_REFOUNDATION.md`. Evidence:
`stage-reports/artifacts/analyzer-005b/`. `PRE_HOLDOUT_2_SHA = 27274ab8c24a17c484158f5e3a0bf091ce85e961` (CI run 101 green).

- **DIMENSION ORIENTATION — PASS.**
  - Every floor-plan label is read in four orientations and every reading is kept (`OcrToken.orientation`,
    `pageVote`); the page-wide vote can no longer delete the right reading before a chain sees it.
  - Each chain decides its own way up from evidence (self-consistency, a scale stated on other chains, leading
    zeros, the sheet's majority), and a way up chosen by a scale never witnesses that scale.
  - Metamorphic tests at 0/90/180/270°; the vote's own tokens are unchanged with or without the hypotheses.
- **SCALE EVIDENCE INDEPENDENCE — PASS** (right and independent on both new blind houses).
  - An independent metric solution per plan frame (`metrics.independent-scale@1.0.0`): one ink one witness,
    decisive readings only, a lexicographic evidence tuple, confidence STRONG/SUPPORTED/WEAK/INCONCLUSIVE, and a
    relation to the vote's scale (CONFIRMED / REPLACED / LEGACY_UNCONFIRMED / ADDED / NO_SCALE).
  - A correction made under a scale never witnesses it; a confirmed scale is never re-fitted, so confirmation never
    moves a model; the resolver scores refutation on values as read.
  - Residual: on REPLACED frames the registration still anchors on corrections made at the new scale.
- **PLAN EXTENT CLASSIFICATION — PARTIAL.**
  - Chain roles from geometry (wall witness; EXTERIOR / INTERIOR); an interior chain that does not span the walls
    never frames the building; a refusal only ever widens; a frame the walls supplied is named and limits the result.
  - Residual: a partial witness (outer walls split by wide openings) can still let an interior chain read EXTERIOR —
    willa-miranda's failure.
- **OWNER DEVELOPMENT SET — PARTIAL.**
  - Marcówki (`6152770f…`), Kosaćce clean and tracked (`5b5ffcf1…`) and G2E (`8fa4a25b…`) are byte-identical; e-OZE
    now PASSES on its first reading (123.99 m², +1.6 %, `b4e76f04…`); the alternate Marcówki page stops with the typed
    `METRIC_RESOLUTION_INCONCLUSIVE`.
  - dom-w-jablonkach completes at 94.18 m² (−5.3 %) on the scale its right-way `1100` states, and misses one printed
    opening; willa-miranda still fails (`PLAN_LAYOUT_REJECTED`).
  - The phone's Kosaćce copy loss is not in text handling (the phone runtime makes the desktop's package, byte for
    byte, from the same bytes); diagnostics now name each dropped copy.
- **PROGRESS TELEMETRY — PASS.** Orientation, scale and extent loops tick; longest silence ≤ 2.4 s one house at a time (≤ 4.9 s with eight houses on four cores; 1.9 and 2.1 s on the blind runs);
  the metric pass costs the same as before, sequentially (121 vs 126 s Marcówki, 152 vs 147 s dom-w-jablonkach).
- **BLIND HOLDOUT ROUND 2 — both ALGORITHMIC_FAIL, not in the refactored metric layer, not patched.** Drawn from 2534
  addresses with seed `1216338c…00cfd0`; each run once, live; evidence `stage-reports/artifacts/analyzer-005b/holdout/`.
  - **Project 1 `dom-w-zurawkach`: ALGORITHMIC_FAIL** (`PLAN_NO_MASSES`, best reading 40–43 m² against 101.7). Scale CONFIRMED/STRONG (5 independent readings as printed, the rotated `800`/`150` the right way up) and the printed extent 11.80 × 9.50 m are right; the garage wing is never proposed as a bay (one side wall runs through the envelope edge, the other reaches 1.04 m < 1.5 m), so the garage floods from its own mouth.
  - **Project 2 `dom-w-modrzykach`: ALGORITHMIC_FAIL** (`PLAN_LAYOUT_REJECTED`, 14.72 m² against 181.98). Scale REPLACED/STRONG (the vote had 0 independent readings; the rotated `1160` the right way up) and the printed extent 18.50 × 11.59 m are right; the walled envelope is 2.02 m of 11.60 m deep, stopped at the garage's back wall because a front of openings leaves no long band.
- **OWNER APK.** `owner-preview-latest`, from `workflow_dispatch` run 104 at `2e5a5bb` (analyzer code = the frozen
  `27274ab`; run 104 is also the final CI, green): arm64-v8a only, versionCode 1104, `0.104.0-preview`, SHA-256
  `9997ee732f6de1c0b57ec99e9dbee61e7faa1196c7c71c561f423e36f49f18dc`, preview signer `6e48fac4…a0da`, resolver 1.3.0,
  metric evidence schema 1.2.0 — each verified from the downloaded file. Open for the OWNER: the phone checklist in
  report §AI.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005B_BLIND_WALL_OUTLINE_FAIL`). Both new blind houses fail, in the
  walled outline (envelope and bays) on a side of openings — willa-miranda's class. CI green is not the verdict.

## Where the opening-aware envelope stands (STAGE BUILDPLAN-ANALYZER-005C)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005C_OPENING_AWARE_ENVELOPE.md`. Evidence:
`stage-reports/artifacts/analyzer-005c/`. `PRE_HOLDOUT_3_SHA = e328121b3aca2dfcec87db07db6277813eb04f34` (CI run 116 green).

- **OPENING-AWARE EXTERIOR ENVELOPE — PASS.**
  - The outline is read from wall-thick ink and classified gaps (glazing, doors, vehicle doors, weak gaps by what
    lies behind them), never from line work; it replaces the long-band box only where it continues the box's
    interior across an unsupported stretch of the box's own edge.
  - dom-w-modrzykach PASS (181.72 m², −0.14 %), dom-w-jablonkach PASS (−0.40 %); willa-miranda (−5.07 %) and
    dom-w-zurawkach (−0.81 %, the house and its garage) are built and fail on storeys; Marcówki, Kosaćce, G2E and
    e-OZE keep their model hashes; no development house moved down.
  - On the blind ARCHON house the outline continued through the glazed living-room side and stopped at the pergola.
- **ATTACHED BODY / BAY RECONSTRUCTION — PARTIAL.** Bodies are named by junction, sides and mouth and built right on
  the three envelope houses; open: party-wall garages still decided by reach in the box reading, a double garage with
  a post, a wing behind a doorway, storeys over attached bodies.
- **CROSS-PUBLISHER GENERIC SOURCE — PASS.** By structure, never by site: Aster VIII 0 → 11 figures and its outline
  documents (hashed, never parsed); the blind DobreDomy page read with no DobreDomy code (11 figures, 17 assets, 4
  documents) and stopped by name where its plans print no dimension.
- **005B METRIC LAYER REGRESSION — PASS.** No metric-layer file changed; one 005A known-set row now allows the
  resolver's named refusal, with its evidence (its sealed metric evidence misreads 16.01 m as 18.01 m; report §T).
- **PROGRESS TELEMETRY — PASS.** The boundary's subphases and counters, cancellable, in Polish on Android; residual:
  5.7 s of silence on a 1625 × 1700 px plan.
- **BLIND ROUND 3** (one ARCHON, one DobreDomy, each run once, live):
  - **`dom-w-azaliach`: ALGORITHMIC_FAIL** — completed at 67.26 m² (−3.48 %), every opening built, but storeys 1 of
    2 and a plan the published figure alone chose. First bad decision, in the metric layer as 005B left it: the
    overall chain on the dimensioned copy is split by a spurious tick and its italic `1035` read `1055`, so the
    sheet scale is 2.46 cm/px where both printed overall dimensions agree on 1.86.
  - **`galaktykaI`: SOURCE_LIMITED_PARTIAL** — the single ground plan prints no dimension (confirmed on the raw copy).
- **OWNER APK.** `owner-preview-latest`, from `workflow_dispatch` run 118 at `b3ad427` (analyzer code = the frozen
  `ca97516`; run 118 is also the final CI, green): arm64-v8a only, versionCode 1118, `0.118.0-preview`, SHA-256
  `eb530f7c66f6d204460dc1ad37c843ca9519d95f028a4ed337cacfa84efd5bec`, preview signer `6e48fac4…a0da`, boundary evidence
  1.0.0, generic reader 1.2.0, resolver 1.3.0, metric evidence schema 1.2.0 — each verified from the downloaded file.
  Open for the OWNER: the phone checklist in report §AE.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005C_BLIND_ARCHON_OVERALL_DIMENSION_MISREAD`). The ARCHON blind
  house fails in the metric layer, below the envelope this stage rebuilt. CI green is not the verdict.

## Where dimension-chain integrity stands (STAGE BUILDPLAN-ANALYZER-005D)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005D_DIMENSION_CHAIN_INTEGRITY.md`. Evidence:
`stage-reports/artifacts/analyzer-005d/` (reviews, development matrix, 16 Evidence Packs, the sealed blind round).
`PRE_HOLDOUT_4_SHA = 286486e6c262afa682c1374a3a8f777a6dcf5cd8` (CI run 120 green).

- **DIMENSION CHAIN TOPOLOGY — PASS.** Every mark on a dimension line is classed against the line it sits on (TICK,
  QUESTIONABLE, REJECTED, with reasons; `metrics.dimension-topology` 1.0.0); a rejected mark never ends a span, totals
  and children are related on values as read. Azalia's mark at 204.5 px is REJECTED and `1055` binds across it
  (77–633); real internal ticks stay; no development model hash moved. On both blind houses every mark, span and
  hierarchy decision on the overall lines was right.
- **OCR LABEL-TO-SPAN BINDING — PARTIAL.** Centring decides the span (PRIMARY / ALTERNATIVE / AMBIGUOUS); one ink is
  one witness; one-glyph alternatives are bounded and named. The bindings were right on both blind houses; the values
  were not: the overall figure was read as another dimension with the printed value outside the bounded readings —
  the reader limit declared before the draw (`it.fails`, blurred figures).
- **METRIC EVIDENCE INDEPENDENCE — PARTIAL.** I2, I5, V3 against the vote and the rivals, and the published figure as a
  verifier only (both blind runs: it chose nothing) held. On `dom-w-dabecjach` two misreads on two chains agreed and
  confirmed a wrong scale STRONG; a recorded total/children conflict and a runner-up fitting the rival did not unsettle
  it.
- **CURRENT e-OZE DEVELOPMENT — PASS** (MUST_COMPLETE: +1.57 %, model unchanged, `1601` read as printed).
- **LEGACY e-OZE COMPATIBILITY — PASS**, in its own lane ("not current acceptance"): the sealed 005A evidence completes
  by the drawing's own reading (−4.21 %, −4.37 %, the figure VERIFIED); decoy figures ×1.25 and ×0.8 are refused by
  name.
- **ANALYZER EVIDENCE PACK — PASS.** Post hoc from the run directory, ON == OFF, byte-deterministic, manifest-verified,
  no publisher pixel; 16 packs committed; the first divergence 005C → 005D on Azalia and both blind first bad decisions
  named from the packs.
- **005C BOUNDARY REGRESSION — PASS; 005C GENERIC SOURCE REGRESSION — PASS.**
- **BLIND ROUND 4** (two ARCHON families, each run once, live, Evidence Pack on):
  - **`dom-w-dabecjach`: ALGORITHMIC_FAIL** — refused `BOUNDARY_RESOLUTION_INCONCLUSIVE` on a plan registered at a
    CONFIRMED/STRONG 2.672 cm/px; the printed overalls state 2.81. First bad decision `OCR_READING` `1580` → `1501`
    (no bounded alternative), joined by `850` → `810`.
  - **`dom-w-tunbergiach`: ALGORITHMIC_FAIL** — completed at −12.47 %, storeys 1 of 3. First bad decision
    `OCR_READING` `1173` → `1117` (both true digits runners-up, the truth two substitutions away); it tied the true
    `1000`, the page vote's scale was kept INCONCLUSIVE, and the challenge kept it (the figure may not choose).
- **OWNER APK.** `owner-preview-latest`, from `workflow_dispatch` run 124 (attempt 2) at `d7a794f` (analyzer code = the
  frozen `286486e`; run 124 is also the final CI, green after one re-run of two jobs that failed before any test ran —
  an emulator-package download and the container smoke's start-up race): arm64-v8a only, versionCode 1124,
  `0.124.0-preview`, SHA-256 `c659270262101aba41ef6ac0b0c321c7f130f5d323ef6487ca97ca0ef6dc5e30`, preview signer
  `6e48fac4…a0da`, metric evidence schema 1.3.0, resolver 1.4.0, dimension topology 1.0.0, boundary evidence 1.0.0,
  generic reader 1.2.0 — each verified from the downloaded file. Open for the OWNER: the phone checklist in report §AG.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005D_BLIND_ARCHON_OVERALL_LABEL_MISREAD`). Both blind houses fail in
  the digit reader under the metric layer this stage rebuilt. CI green is not the verdict.

## Where the numeric reader stands (STAGE BUILDPLAN-ANALYZER-005E)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005E_NUMERIC_OCR_LATTICE.md`. Evidence: `stage-reports/artifacts/analyzer-005e/`
(reviews, calibration, development matrix, 6 Evidence Packs, the sealed blind round).
`PRE_HOLDOUT_5_SHA = 9f7423d90b84fc7ff3d6bb976332539390d25879` (CI run 131 green).

- **NUMERIC OCR CANDIDATE RECALL — PARTIAL.**
  - Each dimension label gets an image-only lattice (`metrics.numeric-lattice` 1.0.0): three ink variants of one ink,
    re-cuts at fixed glyph count, the grammar alphabet, a softmax over glyph scores, and a bounded beam (at most two
    non-top glyphs, 8 values, as-read included).
  - The printed figure is in the lattice for 72 of 81 development labels (005D: 47) and for 189 and 187 of 240 corpus
    labels (005D: 108 and 110).
  - On the round-4 houses `1580` and `850` are now read as printed, and `1173` is in the lattice.
  - Blind round 5: every overall of `dom-w-morelach` is in its lattice. `dom-w-modrzewnicy`'s condensed `2590` is cut
    into three cells and cannot be held.
- **MULTI-GLYPH SEQUENCE DECODING — PARTIAL.** Two-substitution truths the glyph scores support are kept (§30). A label's
  glyph count is never varied, and a truth with two weak glyph alternatives falls under the floor (blind 1 `1950` →
  `1410`).
- **OCR CONFIDENCE CALIBRATION — PARTIAL.**
  - Classes LOW_QUALITY, AMBIGUOUS, SUPPORTED (margin required) and CLEAR come from the reader's evidence only. A
    reading the stability bracket moves is never CLEAR or SUPPORTED.
  - CLEAR is right on 9 of 9 development labels and 80 of 86 corpus labels.
  - A confident misread stays SUPPORTED (declared; blind 1 `1410`).
- **METRIC EVIDENCE INDEPENDENCE — PASS** (one declared exemption).
  - Only the as-read value witnesses; values are selected from the ink's own lattice; the re-solve reads only the
    lattice.
  - Image score, structural support and metric support are recorded apart.
  - The exemption: the kept 005D chains of a confirmed frame stay 005D's (contract R1, B5E-2).
- **FALSE CONSENSUS PROTECTION — PASS.**
  - Two AMBIGUOUS witnesses make at most WEAK. A better-read standing rival or agreeing held alternatives make the
    result INCONCLUSIVE, and the vote is never handed a REPLACE.
  - dabecjach's false STRONG is gone, and no wrong scale reaches SUPPORTED or STRONG under a ±20 % threshold sweep.
  - Neither blind house adopted a wrong scale.
- **CURRENT e-OZE — PASS** (MUST_COMPLETE: REPLACED/STRONG on an overall reading, +1.51 %; `1600` now read as printed).
  Legacy e-OZE is unchanged in its own lane.
- **005D CHAIN TOPOLOGY REGRESSION — PASS.** Mark classes are identical on every shared chain, Azalia's spurious tick
  is still rejected, and no development PASS was lost (16 rows).
- **ANALYZER EVIDENCE PACK — PASS.** The OCR layer and the `OCR_SEQUENCE_CANDIDATES` stage hold ON == OFF, determinism
  and manifests. The first divergence compares the tick stage only on marks both runs recorded, and on both round-4
  houses it is `OCR_SEQUENCE_CANDIDATES`.
- **BLIND ROUND 5** (two ARCHON families, each run once, live, Evidence Pack on):
  - **`dom-w-modrzewnicy`: ALGORITHMIC_FAIL.** Refused `METRIC_RESOLUTION_INCONCLUSIVE`, no scale adopted. First bad
    decision `OCR_SEQUENCE_CANDIDATES` `e00013`: the condensed overall `2590` is cut into three cells by the
    expected-width rule. `1950` is read `1410` SUPPORTED.
  - **`dom-w-morelach`: ALGORITHMIC_FAIL.** Completed at −11.54 %, storeys 2 of 2, openings all built, on the right
    scale (CONFIRMED/WEAK 1.9956). First bad decision `ENVELOPE` `e00427`: the box stops inside the chain extent, the
    east bay is not built and the garage stops short.
- **OWNER APK.** `owner-preview-latest`, from `workflow_dispatch` run 135 at `dab64d6`: the final CI, green at the first attempt. Its analyzer code is the frozen `9f7423d`. Each of the following was verified from the downloaded file:
  - arm64-v8a only, versionCode 1135, `0.135.0-preview`;
  - SHA-256 `1d611c0b177e65e1e15459e738a435caa653898beca6505be708b99981466417`;
  - preview signer `6e48fac4…a0da`;
  - numeric lattice 1.0.0, metric reader 1.3.0, metric solver 1.2.0, metric evidence schema 1.4.0, dimension topology 1.0.0, resolver 1.4.0.

  Open for the OWNER: the phone checklist in report §AF.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005E_BLIND_CONDENSED_LABEL_AND_ENVELOPE_FAILS`). CI green is not the
  verdict.

## Where glyph counts and the envelope stand (STAGE BUILDPLAN-ANALYZER-005F)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005F_ADAPTIVE_SEGMENTATION_ENVELOPE.md`. Evidence:
`stage-reports/artifacts/analyzer-005f/` (pre- and post-reviews with their resolution, calibration, development matrix,
4 Evidence Packs, the sealed blind round). `PRE_HOLDOUT_6_SHA = 65ae015fd1e32e6e0de312b0d78301d9a4d07f03` (CI run 145
green).

- **ADAPTIVE GLYPH-COUNT SEGMENTATION — PARTIAL.**
  - A label's glyph count is a hypothesis of its own (`metrics.numeric-lattice` 1.1.0): admitted by its width against
    the plan's own dimension-font style and by valley and counter topology, never by a template score or a scale; a
    split the style rules necessary is decisive, a merge never is; counter-safe cuts never run through a `0` or an `8`.
  - modrzewnicy's condensed `2590` is now cut into four cells in all three ink variants (005E: three).
  - A count only the style gave, a count the variants disagree on, or a width that fits a count one away as well makes
    the reading AMBIGUOUS. Over-cuts of ordinary labels under another face's style are flagged, not undone.
- **CONDENSED NUMERIC LABEL RECALL — PARTIAL.** 74 of 81 development labels hold the printed figure (005E 72). The
  target's count is recovered, its value is not: `2590` reads `1140`, the `9` read `4`.
- **NUMERIC OCR NON-CIRCULARITY — PASS.** No scale creates, chooses or promotes a count; a value of another digit count
  never contests a scale; the ambiguity tail is recorded beside the values and read by no decision.
- **EXTENT-CONSISTENT ENVELOPE — PARTIAL.** A side the exterior chains state two walls past the box is an
  `ENVELOPE_EXTENT_CONFLICT` (`boundary-evidence` 1.1.0), recorded and judged before the resolver. Morelach's is
  accepted (PASS, −3.12 %). Blind 2's are raised and build nothing, but its envelope still ends inside the stated
  extent: the 005C outline gives up wall and floor the box held.
- **ATTACHED BODY COMPLETION — PARTIAL.** Attached rooms and box completions need a way in, walls, room evidence and
  returns, clipped to their own free floor, the same any way up. On development only Morelach exercises them — the
  house they were iterated on; no blind house had an attached body.
- **TERRACE / FALSE-CLOSURE SAFETY — PASS.** Nothing invented on 20 development rows or the blind round; terraces,
  canopies, carports, walled yards and thin parapets stay unbuilt in five orientations. Declared limit: a wall-thick
  parapet with a glazed balustrade draws exactly like a bay.
- **ANALYZER EVIDENCE PACK — PASS.** The glyph-count and extent-conflict layers hold ON == OFF, determinism and
  manifests; first divergences are named for every house that moved.
- **CURRENT e-OZE — PASS** (MUST_COMPLETE: REPLACED/STRONG, +1.51 %, model unchanged).
- **BLIND ROUND 6** (two ARCHON families, each run once, live, Evidence Pack on):
  - **`dom-pod-milorzebem`: ALGORITHMIC_FAIL.** Refused `METRIC_RESOLUTION_INCONCLUSIVE`, typed
    `DIMENSION_EVIDENCE_INCONCLUSIVE`, no scale adopted. Both overalls read right (`1270`, `650`); first bad decision
    `OCR_SEQUENCE_CANDIDATES` `e00047`: `648` read `608` SUPPORTED at the right count, stating a rival scale.
  - **`dom-w-helikoniach`: ALGORITHMIC_FAIL.** Completed at −18.88 %, 1 storey of 2, on the right ground scale. First
    bad decision `METRIC_RELATION` `e00319`: the attic plan keeps an unsupported page-vote scale and registers onto too
    little of the body; independently `ENVELOPE` `e00335` cuts the ground plan on its outline.
- **OWNER APK.** `owner-preview-latest`, from `workflow_dispatch` run 151 at `6b22582`: the final CI, green at the first attempt. Its analyzer code is the frozen `65ae015`. Each of the following was verified from the downloaded file:
  - arm64-v8a only, versionCode 1151, `0.151.0-preview`;
  - SHA-256 `8aa39e7ba8eec2bf9aa836a5e85edd3b54be2f93409c2307094e130a16856067`;
  - preview signer `6e48fac4…a0da`;
  - numeric lattice 1.1.0, metric solver 1.3.0, metric evidence schema 1.5.0, boundary evidence 1.1.0, metric reader 1.3.0, dimension topology 1.0.0, resolver 1.4.0.

  Open for the OWNER: the phone checklist in report §AF.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005F_GLYPH_MISREADS_AND_BLIND_ROUND_6_FAILS`). CI green is not the
  verdict.

## Where the open-source technology audit stands (STAGE BUILDPLAN-ANALYZER-005G)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005G_OPEN_SOURCE_TECH_AUDIT.md`. Evidence:
`stage-reports/artifacts/analyzer-005g/`:
- the architecture map and integration map;
- the technology matrix (38 candidates × 26 criteria) and the licensing matrix (code / weights / data separately);
- the OCR bake-off, the PDF probe, the CV and geometry probes, the floor-plan ML audit;
- the deployment matrix, the recommendation and the sources.

The harness is in `research/analyzer-005g/` (research-only, not a workspace).

**Audit only.** No production file, model hash, resolver bound or APK dependency changed. 005G consumed no blind
project.

- **SINGLE_REPO_AUDIT — PASS.** BuildApp has no production dependency on Legacy; Legacy was not touched.
- **OCR BAKE-OFF — PASS.** Same crops for every engine. Real labels: 81 from 005E plus 22 transcribed for 005G on
  modrzewnicy and pod-milorzebem. On real labels (exact / trusted / trusted-wrong):

  | engine | result |
  | --- | --- |
  | production reader | 49 / 44 / **10** |
  | PaddleOCR PP-OCRv6 tiny | **103 / 99 / 0** |
  | en PP-OCRv5 mobile | 101 / 96 / 0 |
  | Tesseract | 94 / 86 / 2 |

  On all 775: 309 / **75** wrong against **707 / 4**. The blind-round misreads (`1950 → 1410`, `648 → 608`,
  condensed `2590`) read right at p ≥ 0.997.
  - The best design is **OCR-2 ensemble with a stability bracket**: 631 trusted, 2 wrong on 775; 88 trusted, 0 wrong
    on real.
  - A fallback design is the worst (64 trusted-wrong): the reader's own confident misreads never reach the external
    engine.
- **DEPLOYMENT — PASS on desktop, Node 18 and arm64 V8; device pending.**
  - ONNX Runtime Web 1.30.0 (WASM) runs the pinned model inside the existing analyzer bundle on Node 18.20.4,
    including without ICU, at 44 ms per label.
  - It adds 0 `.so` and about 7.8 MB for every ABI, with no telemetry, and is bit-identical on Node 18 and Node 22 and
    on arm64 V8 (official Node 18 arm64 under qemu).
  - Rejected: native ONNX Runtime Android (+12.4 MB per ABI; ≥ 1.29 adds `INTERNET`, `ACCESS_NETWORK_STATE` and a
    telemetry provider) and ML Kit.
- **PDF / VECTOR — PASS.** PDF.js 4.8.69 (the last Node-18 line) reads Aster VIII's outline PDF: "1:500" and the
  scale bar fitted as geometry agree to 3e-5, and the walls come out as an exact polygon. Galaktyka I's PDF has no
  text; its outlined "1:500" and scale bar are read by the same recogniser. Closing the envelope stays a resolver
  decision.
- **CV — DEFER OpenCV.** `source-cv` is bit-identical on components and morphology.
- **Floor-plan ML — none usable.** No model has commercially clean code + weights + data.
- **Geometry — DEFER.** polygon-clipping throws on rotated walls (REJECT); polyclip-ts and Clipper2 DEFER; JSTS is the
  oracle.
- **Answers to the brief's twelve decision questions**: report §J and `recommendation.md`.

**CI:** run 153 (id 37350693720) on `2c6b615` — **green on every job** (core, Node 18 parity, APK size + emulator, the UI evidence gate, every development-house and analyzer gate). Direct-APK publishing was skipped, as on any push; no OWNER APK is part of this audit stage. The CI record itself is the commit after `2c6b615`.

## Where the external numeric recogniser stands (STAGE BUILDPLAN-ANALYZER-005H)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005H_EXTERNAL_NUMERIC_RECOGNISER.md`. Evidence:
`stage-reports/artifacts/analyzer-005h/` — architecture, model-runtime integrity, parity (Node, x86 emulator, arm64
device), synthetic quality, development matrix OFF and ON, performance, memory, post-review (four red teams and the
resolution), blind round 7 (draw, runs, verdicts, diagnosis, the two Evidence Packs) and the recommendation.

**What exists.** PaddleOCR `PP-OCRv6_tiny_rec` (official ONNX, sha256 `9ef676d6…`, Apache-2.0) on ONNX Runtime Web
1.30.0 (WebAssembly `3398c10d…`, one thread) reads every latticed dimension label a second time, from the same pixels,
in a worker per plan, beside the custom reader. One rule (P2, `source-metrics/src/ensemble.ts`) combines the two; the
metric resolver decides. On in the APK, off on the analyzer API. No fallback, no new `.so`, no Gradle ML dependency,
no runtime network; the model ships in the APK and is verified by SHA-256 before every load. Schema `1.6.0`, lattice
`1.2.0` only when a label was read; otherwise the bytes are the pre-005H ones. The app has an OCR self-test ("Test
zgodności odczytu wymiarów").

- **EXTERNAL NUMERIC RECOGNISER INTEGRATION — PASS.**
- **OCR ENSEMBLE NON-CIRCULARITY — PASS.** Pixels only, cut before the metric solve, opaque keys; the architecture test
  enforces it; 4602 / 4602 development lattice records byte-identical OFF and ON apart from the external fields.
- **NUMERIC TARGET LABELS — PARTIAL.** `tunbergiach` `1173` read (LEADS). `modrzewnicy` `1950` and `pod-milorzebem`
  `648` contested with the right value as candidate, still refused (no wrong building). `modrzewnicy` `2590` read right
  by the model at mean p 0.8955 < 0.90: NOT_CORROBORATING. `dabecjach` `1580`/`850` AGREE (fails on its boundary).
- **NODE PARITY — PASS.** Node 22 / 18 / 18 without ICU: self-test MATCH, fixture analyses hash-identical.
- **X86 EMULATOR PARITY — PASS.** CI run 157: self-test MATCH, live Marcówki equal to the desktop on every hash.
- **ARM64 DEVICE PARITY — PENDING.** No physical arm64 phone reachable. The APK bundle on arm64 Node 18 under QEMU
  gives MATCH (supplementary, not the verdict). OWNER: run the self-test on the phone (checklist in the report §R).
- **OCR MEMORY / LIFECYCLE — PASS** (desktop, emulator). ~100 ms per label, +24 to +36 s per analysis on desktop;
  worker +≤ 108 MB at load, ≥ 44 MB back at exit; peak ≤ 1046 MB desktop, 981 MiB emulator. Watchdog, cancel =
  terminate (0.5 / 1.0 s on the emulator), typed `EXTERNAL_RECOGNISER_FAILED`.
- **EVIDENCE PACK — PASS.** `EXTERNAL_OCR_CANDIDATES`, the recogniser in the manifest, deterministic.
- **CURRENT e-OZE — PASS.** +1.51 % OFF and ON.
- **BLIND ROUND 7 PROJECT 1 (`dom-pod-jarzabem`) — ALGORITHMIC_FAIL.** `BOUNDARY_RESOLUTION_INCONCLUSIVE`, no building.
  First bad decision `LABEL_BINDING` `e00276`: the `900` label bound to the parallel `1100` overall line, which leaves
  the overall unread and lets the extent cut the house above its south wall. External OCR read the overalls right; the
  OFF replay fails the same way. Class: metric (dimension topology).
- **BLIND ROUND 7 PROJECT 2 (`dom-w-arkadiach`) — PASS.** 2 / 2 storeys, openings built, −0.49 %. The external reader
  read the overalls `740` / `940` the custom reader could not; the OFF replay of the same bytes refuses.
- On both blind plans: 9 LEADS all right, 4 confident disagreements with a CLEAR lattice all right, 0 external
  confident-wrong.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005H_ARM64_PENDING_AND_BLIND_7_TOPOLOGY_FAIL`). Not patched after the
  draw. Both round-7 families join the development set.

**CI:** run 160 (`workflow_dispatch`, id 37399397739) on `863b525` — green at the first attempt (39 jobs, 38 green,
`preview-latest` skipped by design). **OWNER APK:** `owner-preview-latest/BuildPlan-owner-preview.apk`, versionCode
1160, 39.4 MB, sha256 `c9cf22daf59cd7f38422d4d59eef89c1d06c15af2e1ba03c2a78694db0f24e90`, arm64-v8a only, the same five
`.so`, preview signer `6e48fac4…`, model `9ef676d6…` and WASM `3398c10d…` inside, verified from the downloaded file
(report §R).

## Where the visual asset study stands (STAGE BUILDPLAN-ANALYZER-005R)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_VISUAL_ASSET_EXTERIOR_JSON.md`. Evidence: `stage-reports/artifacts/analyzer-005r/`
(recommendation: `recommendation.md`). Harness: `research/analyzer-005r/` (never imported by production; publisher pixels, pages, captions
and weights stay outside Git and never reached a remote model; isolation block in `tests/architecture/research-isolation.test.ts`).

- **Audit (before experiments).** Production roles are text/channel claims only; `DocumentRole` has no interior, photo or other class.
  `archon.ts:98` turns "wizualizacja" into PERSPECTIVE_RENDER and `analyze.ts:164` runs those frames through the elevation extractors.
  Of the 14 exterior kinds, production builds only a balcony/railing fragment and plan openings from images. Publisher description text (e.g. about a pergola over the
  terrace) is never read. Measured through the carousel's original↔thumbnail anchors, the incumbent gives PERSPECTIVE_RENDER
  to 204 interiors (97 DEV, 107 EVAL; 134 of them only through the anchors) and 39 exterior renders alike.
- **Sources.** ARCHON is usable for local research. DobreDomy (terms §7.2), Archipelag and Domy w Stylu are SOURCE_NOT_USABLE (consent
  needed), and no DobreDomy image was fetched. Earlier stages processed DobreDomy, which leaves an open question for OWNER.
- **Roles (EVAL, lineage groups).** Under the preregistered truth, V1 has 90.5 % coverage and 1.9 % risk, but 0/20 exterior renders
  correct, as does every other contender. Correcting the truth (15 styling views in the interiors carousel, 150 `widok-N` page copies;
  post-hoc) gives V1 46/46 exterior renders, but its risk bound of 6.15 % fails §8 (≤ 5 %). Letterboxing flips 97.7 % of that model's
  outputs, including every exterior route, so V1 reads format, not content. V2's routing is degenerate (everything INTERIOR up to τ 0.85
  on DEV). N1 was falsified by its own preregistered test.
- **Exterior features.** On synthetic truth with ideal routing, V2 finds windows and doors only; it finds 0 of the target assemblies
  except 11/40 balconies and 2/51 railings. On real interiors it puts 253 windows and 153 "exterior doors". No real-image feature truth
  exists, so the real-image feature question is NOT_MEASURED.
- **Edition identity.** 64 byte-identical assets are shared across editions (interiors and untyped images only), and 13 near-duplicate
  exterior/elevation groups span editions. The "rarytasy-g2e" development row is Dom w rarytasach 5 (G2E), not OWNER's anchor.
- **Contract and gates.** `research.visual-observations.0.1` / `visual-edition-summary.0.1` have a closed schema. Of reviewer A's 25
  bypass documents, 24 are unit tests and the 25th is checked by the assembler (DANGLING_SUPPORT, M13). 13/13 mutations are killed. 6 100 documents validate with 0 violations, and all hard gates are 0 —
  by abstention. V2 is deterministic (1 537/1 537 identical rows across two runs); V1 features are identical on Node 22 ×2 and 18.20.4.
- **Reviews.** Three reviews, each P0/P1 re-run by two skeptics: 0 P0. The confirmed P1s were the validator bypasses, two truth defects,
  an interior control that could not fire, and V0a byte-only matching. All were fixed or measured as sensitivity in addendum C, and the
  recommendation still follows from §8 on the preregistered truth (V1: 0 of 20 exterior renders correct, EXTERIOR_RENDER
  coverage 10 %, risk upper bound 5.43 %). The post-hoc sensitivity does not rescue V1: under C12 its risk upper bound is
  6.15 % and its exterior routes come from the format shortcut (A1).
- **Recommendation: NO_SAFE_VISUAL_CANDIDATE** (ARCHON only). OWL-ViT B/32 is LICENSE_BLOCKED for the product: its card says
  "research output", and its data licences are not stated. The strongest router signal is the publisher's page structure, which the
  adapter ignores; using it is a production stage that needs OWNER authorisation. 005S has not been started; ARM64 is pending.

## Where evidence integration stands (STAGE BUILDPLAN-ANALYZER-005Q-CHAIN)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Q_CHAIN_EVIDENCE_INTEGRATION.md`. Evidence: `stage-reports/artifacts/analyzer-005q-chain/`.
Harness: `research/analyzer-005q-chain/` (challengers are patches applied to a copy outside the repository; never imported by production;
isolation block in `tests/architecture/research-isolation.test.ts`, which also runs the post-review negative tests).

- **Causal audit (before any challenger).** The printed number is lost in the chain: substitution readings vote the legacy scale
  (`chains.ts:259-288`; Murajach 1020→1010 seeded the scale it later "confirms"), the scale picks a reading inside a span with no substitution
  penalty (`chains.ts:681-682`; Goździkowce 1385→1382), CHAIN_CORRECTED values anchor the registration of that scale (`extract.ts:997`; 570
  anchors on the 45 extract rows), and correct ink is gated out of the re-solve (`metric-solution.ts:1231`, `:1303`; 25 labels bound but
  unstated). CC/DERIVED values become SOURCE_EXACT geometry without an origin check (`layout.ts:1139`, `emit.ts:193`). OCR is the first bad
  link for 3 of 110 primary labels.
- **Challengers (48 development rows, full extract→solve replays, same evidence and truth).** C1 ink-first statement + READ-only anchors;
  C2 geometric span (production's own centring constants); C3 no OTHER_AXIS_SCALE/joinedCm orientation; N1 lattice re-solve not skipped
  (own algorithm, after D7 was shown); C4 = C1+C2+C3; C1N1.
- **Result: no safe adoption.** All six fail G1 (material known-good changes: C3 2, N1 5, C1 11, C1N1 11, C2 12, C4 14), G2 and G3.
  Ink-first raises value-correct labels but mostly on unverified, scale-chosen spans (C1: verified 5 → 10, 12 of 41 on implausible spans,
  spurious certainty with span audit 4 → 16), turns kosacce PASS into +11.2 %, moves S1's registration +78 % and rarytasy-g2e's X +45 %
  with an unchanged footprint, and states one ink on two spans. N1 doubles verified correct bindings at 21 PASS but removes marcowki's
  balcony and jarzabem's porch and gives S4 a +5 % Y scale on one correction.
- **Facts learned for the harness.** The published footprint is an input of the production solver in every variant (layout gate > 20 %
  refuses; plan resolution ranks by it), so "agrees with the published area" is not an independent witness; the footprint is a weak guard of
  the scale (registrations move +45 … +182 % at an unchanged area).
- **Reviews.** Three reviews, each P0/P1 re-run by two skeptics: 2 P0 (G2c X-only; unverified bindings counted correct) and 6 P1 (G2d per
  row, questionable binding truth, C4's S1 attribution, one ink on two spans, abstention never counted, published footprint in the solver)
  fixed in the scorers and gates (addendum C) with 11 negative tests; no verdict changed. Mutations 8/8 killed; S1 and S2 hold.
- **Recommendation: NONE.** Next, for OWNER authorisation only: let the ink replace a correction only on a span the label measures
  geometrically, once, and only then let it anchor; account for every known-good model change against the drawing. 005R (visual pilot)
  unchanged and pending; 005S future; ARM64 for 005H pending.

## Where full-plan OCR and binding stand (STAGE BUILDPLAN-ANALYZER-005Q-OCR)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Q_OCR_FULL_PLAN_BINDING.md`. Evidence: `stage-reports/artifacts/analyzer-005q-ocr/`.
Harness: `research/analyzer-005q-ocr/` (never imported by production; isolation block in `tests/architecture/research-isolation.test.ts`).

- **What was measured.** On 9 floor-plan sheets (7 families; failure anchors glogownikach, murajach ×2 copies, gozdzikowcach; controls
  marcowki (smoke), kosacce-clean, zurawkach, A06, D02), a pinned PP-OCRv6 tiny DB detector (Apache-2.0, 1.78 MB) on the full-resolution
  page in overlapping tiles, read by the SAME deployed PP-OCRv6 tiny recogniser, against the sealed incumbent (classic tokens → lattice →
  crop recogniser). Truth is local only: 005O prior transcriptions, PP-OCRv6 medium + Tesseract agreement, and a correlated sensitivity tier.
- **Discovery is not the bottleneck.** Contender-independent truth: B0 45/51, B1 46/51. Primary: B1 +1 new correct value of 110; 4 labels
  never proposed. Murajach's 256 / 209 / 95 stay unmeasured (no proposer, no extracted line).
- **The loss is after reading.** 33 read right but not bound; 26 statement values ≠ ink (23 CHAIN_CORRECTED, 5 against a correct token);
  6 not kept by the ensemble; 49 of 67 registration anchors are CHAIN_CORRECTED (100 % on murajach and gozdzikowcach).
- **Binding.** Blind geometric assignment 17 right / 1 wrong vs the incumbent 13 / 2 / 4 unbound on 19 binding-truth labels (controls and
  S1/S4 only). No false-confident scale.
- **Cost (x86, WASM, estimated for Android only).** Detector ~1.8 s per 853 px sheet; reading every box both ways 10–31 s per sheet.
- **Not run:** human spot review (request list committed), solver replay (stop rule: no added evidence), device test.
- **Recommendation:** do not ship a full-page detector; a separate, narrow integration experiment at the chain/decision boundary
  (ink-first statement values, CHAIN_CORRECTED never an anchor, blind binding with UNRESOLVED), for OWNER authorisation.
  005R (visual pilot) unchanged and pending; 005S future.

## Where the exterior boundary stands (STAGE BUILDPLAN-ANALYZER-005Q)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Q_SOURCE_GROUNDED_EXTERIOR_BOUNDARY.md`. Evidence: `stage-reports/artifacts/analyzer-005q/`.
Production changed only in `packages/reconstruction` (layout inference 1.1.0 → 1.2.0); `apps/`, `.github/`, lockfile, schema packages and the embedded OCR assets are byte-identical to `04d5568`.

| field | state (measured) |
| --- | --- |
| FIRST BAD (glogownikach) | FACE family at a correct scale and extent: the band claim breaks an exact tie toward the inner face (S) and a CHAIN_CORRECTED solver tick wins the E band; thinning and the snap cut the body on both inner faces (−8.04 %); the strips became zones → recesses → 3 PAVED terraces of mostly wall poché; `emit.ts` labelled the ring SOURCE_EXACT. 005P's "minCellM 0.44" falsifier refuted (emission refuses a wall-thick cell row) |
| FIRST BAD (krasnokwiatach) | PIER + stepped plan: no long band on either stepped facade (window / garage door between piers), outline leaks through POST-read piers; extent and scale right; published area includes roofed open areas, so a correct walled model cannot reach ±6 % while a false scale can |
| LAYOUT 1.2.0 | `wallStripsOf`: wall-thick (≥ 0.7 wall), long (≥ 2.5 walls) bands filling the strip between envelope and extent over ≥ 25 % of a side → AMBIGUOUS gap "the outer face of the building's <side> wall"; bodies on the covered stretch lose MEASURED on that axis; v2 reads no recess/return/terrace there; ring and MASS SOURCE_DERIVED; a platform beyond is named, not built. The strip stays a ZONE (the world frame never moves) |
| 46 ROWS | 1 row changes (glogownikach: 0 terraces, 0 returns, 2 named faces, SOURCE_DERIVED; −8.04 % unchanged); 0 known-good change; PROD3 = N1a except gap text; deterministic; G10 holds at unit level (end to end, orientation decides through the base's band-claim tie whether a strip exists at all) |
| NOT ADOPTED | C1 (−5.86 % on glogownikach, −12.23 % on helikoniach, but openings re-bound without evidence); C2 (fabricates elsewhere); N1 (moved the frame); N2 (changes 3 known-good rows: OWNER decision) |
| LIMITS | glogownikach still ALGORITHMIC_FAIL; its real niche floor and garage pier, which the base read as parts of a false recess, are now neither built nor named; sliver terraces on known-good rows, `emit.ts`'s global SOURCE_EXACT, PIER family and the terrace-extension emission failure on mirrored outlined platforms recorded, not repaired |
| BLIND 12 | `dom-w-tymianku` PASS (−5.48 %), `dom-w-daliach` PASS (+0.39 %); OLD = NEW byte-identical; TARGET_CLASS_EXERCISED = NO; daliach: two PAVED terraces over a garage floor and a planting strip (PIER family, identical in OLD) |
| ARM64 DEVICE PARITY | still PENDING (005H); `owner-preview-latest` not overwritten; no APK published |

**Stage: PARTIAL (`PARTIAL_BUILDPLAN_ANALYZER_005Q_FAIL_CLOSED_ONLY_TARGET_NOT_EXERCISED`).**

## Where the metric guard stands (STAGE BUILDPLAN-ANALYZER-005P)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005P_ARCHITECTURE_FIRST_METRIC_GUARD.md`. Evidence: `stage-reports/artifacts/analyzer-005p/`.
Production changed only in `packages/reconstruction` (plan resolver 1.4.0 → 1.5.0); `apps/`, `.github/`, lockfile and the embedded OCR assets are byte-identical to `5906afa`.

| field | state (measured) |
| --- | --- |
| ARCHITECTURE | 11 subsystems mapped; one recurring defect: a single reader's observation passed on as the decision. ADR: no new subsystem, a typed contest record + an explicit consumer policy at one seam (`architecture/`) |
| FIRST BAD (44 rows) | 18 NONE_PASS, 10 TOPOLOGY_BOUNDARY, 7 INSUFFICIENT_SOURCE, 4 BINDING_OR_CHAIN, 5 single others; only glogownikach's refusal is carried by the as-printed view, and its first bad decision is a grid face/snap (−8.04 %) |
| PLAN RESOLVER 1.5.0 | `statement-contest.ts`: per statement, what its confident readers (AS_PRINTED, LATTICE CLEAR/SUPPORTED, corroborating EXTERNAL) read. Source conflict only: a contested statement refutes the registration only if no reading fits, spares a rival or joins OUTER_TOTALS only if every reading fits, defends if one fits; readings the frame's solution cites are set aside (N1a). Ranking, lattice scales, isotropy, re-reads and T2 read as 1.4.0. Triggers ⊆ 1.4.0's (proved, frozen 1.4.0 oracle, 96 000 + 20 000 random plans). A withdrawal is traced (`SOURCE_CONFLICT_REVIEW`: doubted, cited) and leaves an AMBIGUOUS gap |
| 44 ROWS | completed 22 → 23, PASS 18 → 18; glogownikach completes at 2.6234 (truth 2.6286) but its model is wrong (−8.04 %, three artifact terraces, an inner-face ring labelled SOURCE_EXACT) where 1.4.0 refused; eoze same path, share 0.3708 → 0.3348; strip-external = 1.4.0 |
| LIMITS | correlated-reader risk (glogownikach's remaining defence is the same recogniser the solution leans on; corroborating PP-OCRv6 wrong 0/459, ≤ 0.65 % per statement); clause 2 rival-side withdrawals (synthetic only) |
| BLIND 11 | `dom-miniaturka` PASS; `dom-w-krasnokwiatach` ALGORITHMIC_FAIL — the walled envelope took the middle 780 cm strip of a 430 + 780 + 400 plan at a correct scale (TOPOLOGY_BOUNDARY); both identical under 1.4.0; TARGET_CLASS_EXERCISED = NO |
| ARM64 DEVICE PARITY | still PENDING (005H); `owner-preview-latest` not overwritten |

**Stage: PARTIAL (`PARTIAL_BUILDPLAN_ANALYZER_005P_BLIND11_TOPOLOGY_FAIL_TARGET_NOT_EXERCISED`).**

## Where metric evidence stands (STAGE BUILDPLAN-ANALYZER-005O)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005O_METRIC_EVIDENCE_OSS_BAKEOFF.md`. Evidence: `stage-reports/artifacts/analyzer-005o/`.
Research only: production, lockfile, `.github/` and the embedded OCR assets are byte-identical to `b680cd4`.

| field | state (measured) |
| --- | --- |
| AS-PRINTED SOURCE | plan resolution (`statementsOn` / `asRead`) reads the classic template token text; nothing in `packages/reconstruction` reads the lattice or the PP-OCRv6 ensemble |
| READERS ON 782 TRANSCRIBED REAL LABELS (38 families; truth = blind double transcription of the crop) | frozen as-printed value wrong when stated 55.5 % (59.3 % de-duplicated); literal classic token text 69.1 %; lattice CLEAR/SUPPORTED 26.1 %; PP-OCRv6 top 4.9 %; PP-OCRv6 corroborating 0/507; TOP-K recall at the first lattice/ensemble 83.6 %; ≈ 23 % of statements on frames with a known scale are bound to a span their true value does not fit |
| GLOGOWNIKACH | first bad (d): the as-printed view ignores the ensemble (541 CONTESTS, 870 LEADS, both p ≥ 0.9995, stable). Under M1 it builds at 2.6234 cm/px (truth 2.6286); still ALGORITHMIC_FAIL (footprint −8.04 %) |
| MURAJACH | refusal correct (page vote 2.451 vs ≈ 1.554 true). First bad: line extraction (logo-split 1020, wall-crossing ticks) and the v49 orientation (legacy fallback against a 740 at p 0.99991). 79 chains = 11 meaningful lines, 15 printed dimensions. No M-variant can reach it (metric layer); M4-diag (orientation by the reader's posterior, decision level): 171 right / 0 wrong where truth knows |
| AKEBIACH | EXTENT, `NO_KERNEL_BOTTLENECK`: piers dark in the ink but missing from the band set; noding needs a 34 px (rectangles) / 41.8 px (axes) snap, every tolerance in use ≤ 24 px, and the pergola false closure is at 47 / 54.7 px; the door is a semantic decision on which the incumbent's two classifiers disagree |
| BAKE-OFF (44 cases) | M1/M3/M1P/M1b/M3b: 23 completed, 18 PASS, 0 false-confident, 0 known-good model change (glogownikach, jarzabem changed; decision path changes on rarytasy-eoze, milorzebem, akebiach). M2/M3/M3b: an adverse refusal reason on kosacce-area-alone (prefers 1.449 vs truth 2.406). M2: no model change. Label level: stated-wrong 372 → M1 122, M3 108, M2 332 |
| OSS | JSTS/Clipper2/polygon-clipping not run (no bottleneck); PDF.js not on the failing path, DEFER (7/44 packages record 1:500 outline PDFs/DWGs, none of the three failing ARCHON houses); ELSED not reopened; PP-OCRv6 re-read tested (no gain over M1; Node 18 bit-identical) |
| ARM64 DEVICE PARITY | still PENDING (005H) |

**Stage: research PASS (see the report's final token).**

## Where compound facades stand (STAGE BUILDPLAN-ANALYZER-005N)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005N_COMPOUND_FACADE_BODY_RELATION.md`. Evidence: `stage-reports/artifacts/analyzer-005n/`.

| field | state |
| --- | --- |
| BASELINE FACADE TOPOLOGY | measured before any edit (`baseline-compound-facades.json`, `root-classification.md`): gozdzikowcach `COMPOUND_GAP_NOT_SEGMENTED` (recess mouth + return + garage door read as one 7.76 m gap); murajach `EXTENT_EXCLUDES_ATTACHED_BODY` (its "6.45 m mouth" is an interior line) |
| COMPOUND SPANS | a wide gap on an envelope side is read from the boundary's wall-solid layer (`compound-facade.ts` 1.0.0); every gap read is recorded, cut or left whole; none on unscaled plans |
| SEPARATORS | WALL_RETURN (≥ max(0.9 m, 3 walls) of wall inward) or FACADE_PIER (a stretch of a wall body); posts, short marks and thin lines never; more than 8 candidates → left whole |
| ATOMIC INTERVALS | each decided on its own infill (not dashed, not a pattern, stopping at ink jambs), callout (never across a separator; closes only walled deeper than a recess with nothing drawn across), signature and pocket (own width; siblings sharing a space weighed jointly; order-invariant) |
| RECESS SEMANTICS | mouth open, back wall (≤ 4.5 m; between bare returns only glazing where both returns end) added as a grid line and shut; cells RECESS, never BUILT |
| GARAGE RELATION | closed by its own drawn door or its own callout; a blank garage is not fabricated; the wall-joint extent keeps an attached garage (one hop, a detached one never) |
| OPEN-SIDE SAFETY | carport, loggia, porch on posts, covered terrace, passage, corner recess, missing return: open in five orientations |
| MURAJACH | not this root. The extent fix puts its garage in the plan; the row still fails, now on METRIC (2.451 cm/px registration, 5 labels on 79 dimension lines), same refusal code |
| GOZDZIKOWCACH | merged OPEN_SIDE gone: return separator, recess (1.22 m back wall, line added), garage built; first bad moves to MODEL_EMISSION (chimney 0 m, no main roof), independent |
| JARZABEM | different topology (single mouth, step-line infill), unchanged, not tuned |
| CYKLAMENACH CONTROL | unchanged |
| 005L STOREY REGRESSION | none (every storey row's model identical); two-storey end-to-end fixture with a compound ground front |
| DRAWN GAP RULE OFF | yes (gate + M8) |
| NON-CIRCULARITY | gates (imports, vocabulary, house names, frozen numbers) and the executed decoy; M4, M10 killed |
| ORDER INVARIANCE | shuffles + five orientations green; span rows replayed twice byte-identical |
| PERFORMANCE | median read 0.97×, layout 1.01× (interleaved, 42 rows); reader ≤ 6.9 ms per row |
| COUNCIL | 5 reviewers + verification (9 P0/P1 confirmed and fixed) and a second round on the fixes (1 P0 + 3 P1 confirmed and fixed); `post-review/` |
| PRE_HOLDOUT_10_SHA | `d7873977aac89d6283e41f94ec1942b570adceaf` (CI 38297543325 green) |
| BLIND ROUND 10 PROJECT 1 | `dom-w-glogownikach` (garage stratum): ALGORITHMIC_FAIL; first bad METRIC (541 → 501, 870 → 810 misreads state a second scale; plan resolution refuses) |
| BLIND ROUND 10 PROJECT 2 | `dom-w-akebiach` (unstratified): ALGORITHMIC_FAIL; first bad EXTENT (envelope short of a 0.96 m rear and a 4.30 m garage projection; completions refused; core floods through the 6.86 m projection mouth) |
| TARGET_CLASS_EXERCISED | NO — neither house has a recessed entrance beside another mouth on one facade line |
| OWNER APK | published: versionCode 1212 (run 212 on `f091d15`, green), SHA-256 `1d009f91…afa51`, preview signer, arm64-v8a only, same five `.so`, OCR model/dictionary/WASM unchanged, analyzer bundle +30 KB; verified from the downloaded file (report §T) |
| INHERITED ARM64 PARITY | PENDING (005H physical-phone gate; not inferred from the emulator) |

**Stage: PARTIAL_BUILDPLAN_ANALYZER_005N_BLIND10_METRIC_EXTENT_FAIL.** Every §45 condition holds except a fresh blind
round without ALGORITHMIC_FAIL; both failures are upstream of the compound reading, which neither house exercised.

## Where the visual referee v2 stands (STAGE BUILDPLAN-ANALYZER-005M)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005M_VISUAL_REFEREE_V2.md`. Evidence: `stage-reports/artifacts/analyzer-005m-vr2/`.

**Scope.** Research only. Production, Android, the resolver and every model decision are unchanged; no OWNER APK; no
fresh blind. No weight, checkpoint or picture entered Git history: `history_gate.sh` checks every commit since the base
for weight and picture magic bytes, and the isolation test checks the tree.

**Bake-off.** Four mandatory small VLMs, llama.cpp on CPU, five information contracts per question (A crop, B plan, C
marked plan, D marked plan + crop, E + analyzer overlay), closed JSON with UNRESOLVED.
- **Phase 1** (30 questions; pre-registered on CONFIDENT_WRONG_RATE): InternVL3.5-2B, Qwen3-VL-2B and Qwen3-VL-4B
  advance; SmolVLM2-2.2B does not.
- **Phase 2** (152 questions × 5 modes; 137 distinct questions + 15 transform twins). The best, on a point estimate, is
  Qwen3-VL-2B in D:
  - 69.1 % exact, **30.9 % confidently wrong** (its error rate: it says HIGH on every answer);
  - on real development questions 77 % / 23 %, above the 62 % first-option prior (+15.5, +2.1 … +26.7), but not above
    a per-class majority fitted on the scored set;
  - on the synthetic families, at chance;
  - counterfactual pairs: both members right in 2 of 10 context pairs (chance is 2.5) and 1 of 16 local pairs; the
    models answer per family, not per drawing;
  - no A → D context gain distinguishable from zero;
  - 0 UNRESOLVED.
- **The body-relation subgroup.** On TERRACE_VS_BODY and BODY_REGION real questions it was right on 29 of 30, including
  the three 005L failure questions. Post hoc; the first target for a frozen real set.
- **The confidence signal.** Every model says HIGH on nearly every answer, so CONFIDENT_WRONG ≈ wrong. No probability
  threshold approaches the 0.5 % gate, and the in-sample zero-error regions fail when checked on held-out questions.

**Teacher and student.**
- **Teacher.** Qwen3-VL-8B (RUN, CPU subset, Q4_K_M) scores 57.5 % on 24 shared questions. Under constrained decoding
  it gives one answer to both members of 20 of 21 TRAIN counterfactual pairs, and its probability does not separate its
  TRAIN answers (AUROC 0.58). A free-text-first prompt separated 2 of 3 pairs it was tried on. It is not a usable
  soft-label source as run.
- **Student.** DEFERRED_ENV. The dataset format is implemented on vrgen2 2.1 (2,000 / 400 / 400 independent drawings,
  a SEALED split). In 2.1 the crop-only abstention target is a function of the class for three classes, so the builder
  refuses the set until the generator adds crop-decidable members. A CPU probe measured 31 s per LoRA step (≈ 1,400 h
  for three epochs).
- **Licence of the smallest base.** SmolVLM2-500M is not commercially clean; SmolVLM-500M-Instruct v1 is cleaner, not
  clean (its SmolLM2 backbone carries a Llama 3.1 output clause). Qwen3-VL-2B has no known licensing blocker.

**Deployability.** Qwen3-VL-2B's smallest pack is 1.55 GB (quality unmeasured), ≈ 2.1 GB of RAM estimated, with a
standalone mode-D question taking ≤ 33 s on this CPU. Gemma 3n is gated; a fine-tune → nested-slice → LiteRT path is
undocumented.

**Review and next.** Six reviewers. Round 1: 0 P0, 19 P1. Round 2: 0 P0, 4 P1. All resolved.
**NEXT: RETURN_TO_DETERMINISTIC_BODY_RELATION**: fix murajach's recessed-entrance / garage-door body relation
deterministically. No small VLM meets, or can be shown on the real data that exist to meet, the 0.5 % gate.

## Where storey registration stands (STAGE BUILDPLAN-ANALYZER-005L)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005L_STOREY_REGISTRATION.md`. Evidence: `stage-reports/artifacts/analyzer-005l/`.
It holds:
- the baseline and the architecture;
- the synthetic corpus and emitted-geometry records;
- the development matrix and the storey-registration artifact;
- mutation and knob results, order invariance and performance;
- the post-review and the blind round;
- the recommendation.

**What changed in production.** Storey registration, the storey-support relation and per-storey footprints, in
`packages/reconstruction`. `LAYOUT_INFERENCE_VERSION` is 1.1.0, carried in the run's versions. The Evidence Pack is
1.3.0, adding `14b-storey-support.json` and the STOREY_SUPPORT stage.

- **STOREY BASELINE — measured.** At the starting code `a70047f`, A06, A07, A01, D00, żurawkach and gozdzikowcach
  generated no placement for the other plan: its envelope took in a publisher mark, an eave or roof planes. Support was
  "the envelope covers ≥ 50 % of a body", and the emitter copied the ground ring upstairs. A03 and jabłonkach passed by
  accident (`baseline-storey-registration.json`).
- **PLAN ALIGNMENT — FIXED.** Wall-on-wall correspondence over bounded named hypotheses: stated chains, printed
  scale, fitted rectangle, facade wall pairs and same pixel scale. Each is recorded with its basis. The score is a true
  Dice share of long walls, and ties are decided at the walls' own pixel resolution. A printed scale or a statement is
  held, or refuted, on the record.
- **UPPER BUILT REGIONS — FIXED.** Every walled body of the other plan is weighed, never its envelope. The body test is
  the base's, plus storey-wall thickness, so a parapet is no storey. Sides are reached to the facade walls.
- **SUPPORT RELATIONS — FIXED.** Directional shares. SUPPORTS needs a room's span on both axes, otherwise INCIDENTAL.
  The overhang is decided by erosion and named when BEYOND. A body reaches a storey only through the one between, and
  near-tie bodies are disputed and named.
- **PER-STOREY FOOTPRINT — PASS.** Each storey's footprint is its own plan's walled body on each mass. L-shaped storeys
  are built as their largest rectangle; the rest is a named gap.
- **EMITTED UPPER GEOMETRY — PASS.** Per-storey rectangles reach rings, openings, interior hosts, slabs and attached
  roofs. The ground ring copied upstairs (M6) is killed by five end-to-end PNG→model fixtures.
- **GARAGE/WING SAFETY — PASS.** No development garage gains a storey. M2 and M7 are killed.
- **A06 — FIXED.** ALGORITHMIC_FAIL → PASS: 2 / 2 storeys, +0.18 %. The attic plan is placed by facade wall pairs, and
  its walled body stands on the main body and the porch. The overhang beside the porch is named.
- **A07 — FIXED.** ALGORITHMIC_FAIL → PASS: 2 / 2, −0.37 %. Placed by wall pairs; the three publisher-mark "regions"
  are not bodies.
- **A01 — storey fixed, row still FAIL.** The attic is registered and stacked on the main body. The run still stops
  on the pre-existing ground-floor window FILL_TOO_LARGE (the same window as before 005L).
- **D00 — storey fixed, row still FAIL.** The attic is registered and stacked. The footprint is still −18.71 %: the
  ground plan misses the garage.
- **DEVELOPMENT MATRIX — PASS.** 40 rows. Four go FAIL → PASS (A06, A07, żurawkach, tunbergiach) and no PASS row turns FAIL.
  Marcówki keeps its 005K model `6152770f`, as does willa-miranda. Two other models move with their verdict kept: the
  morelach upper interior, and D00's attic.
- **DRAWN GAP RULE OFF — confirmed.**
- **ORDER INVARIANCE — PASS.** Family A: no row moves in 8 shuffles. Family B, the chain-order debt, now reaches a
  storey decision on two rows refused at plan resolution (A04, gozdzikowcach). It is measured, not repaired.
- **NON-CIRCULARITY — PASS.**
  - The layout reads only its own option keys; a Proxy test proves it.
  - `structural.ts` names published areas in exactly three lines.
  - Vocabulary and frozen-literal gates; executed decoys.
  - M4 and M8–M10 killed.
- **PERFORMANCE — PASS.** Layout median 807 → 817 ms; analyzer wall per row 22.75 → 23.0 s (+0.9 %). Alignment
  (1.5 ms) and support (+45 ms) are explained.
- **COUNCIL — closed.**
  - Five reviewers, CHANGES_REQUIRED at `4ad69fe`: 7 P0, 20 P1, 24 P2.
  - Every finding is fixed, recorded, documented or accepted (`post-review/resolution.md`).
  - The fixes' own two full-suite regressions are fixed with tests.
- **FREEZE.** `PRE_HOLDOUT_9_SHA = 8f5f3c5903bc8cfe168667f6b5dcfdb995eaf4cd`; CI run 37595482179 green.
- **BLIND ROUND 9 PROJECT 1 — `dom-w-murajach` (stratified, plan storeys [1, 3]): ALGORITHMIC_FAIL.**
  - Typed `METRIC_RESOLUTION_INCONCLUSIVE`.
  - First bad decision: **BODY_RELATION** on the ground plan. A recessed entrance beside the 250 cm garage door leaves
    the body unenclosed and the garage outside the extent, so the attic plan becomes the base. The ground storey's own
    7 m² of closed rooms is refused at the gate.
  - At the 005K code the same evidence emits the attic outline as the ground floor (−13.5 %, also ALGORITHMIC_FAIL).
- **BLIND ROUND 9 PROJECT 2 — `dom-w-cieszyniankach` (unstratified): PASS.** Single storey, −5.1 %, every opening built.
- **INHERITED ARM64 PARITY — PENDING.** 005H's on-device check is the OWNER's; no emulator evidence is substituted.
- **OWNER APK — published, versionCode 1193.**
  - Run 193 on `99b0eea`; SHA-256 `ee9ff7e7…42b6c5`; preview signer `6e48fac4…a0da`; arm64-v8a only.
  - The same five native libraries; the OCR model and WASM are byte-identical.
  - Only the analyzer bundle changed (+50 KB). The Polish checklist is in the report §T.

**CI (closing).** Run 193 (`37610696420`, workflow_dispatch) on `99b0eea`: green on attempt 1, 40 jobs pass, 1 skipped,
UI evidence gate included. The freeze run 37595482179 on `8f5f3c5` was green too.

**Stage: PARTIAL_BUILDPLAN_ANALYZER_005L_BLIND9_BODY_RELATION_FAIL.** Every §45 condition holds except a fresh blind
ALGORITHMIC_FAIL, whose first bad decision is upstream of the storey work.

## Where the gap evidence stands (STAGE BUILDPLAN-ANALYZER-005K)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005K_GAP_EVIDENCE_DRAWN_GAP.md`. Evidence: `stage-reports/artifacts/analyzer-005k/`.
It holds:
- the baseline and the UI preflight;
- the gap-evidence schema;
- the gap-set protocol, exclusion manifest, draw ledger, manifest and labels;
- the results and the constant control;
- the development matrix, mutation results, order invariance and performance;
- the fresh-set verdicts, the post-review and the recommendation.

**What changed in production.** One change, behind an OFF flag (`drawnGapRule`; the product never sets it):
- every WEAK boundary gap carries a trace and a source-addressable record (`frameId / decompositionId / gapId`, crop
  rectangle + ink-mask SHA-256, never pixels);
- digest and Evidence Pack `12b-gap-evidence.json`;
- boundary evidence 1.2.0, Evidence Pack 1.2.0.

With the rule OFF every model hash equals the pre-005K one.

- **UI EVIDENCE HARNESS — PASS.**
  - The 005J `openStage` race is fixed in test code only (`Evidence.awaitExactlyOne`, `clickExactlyOne`, `stageList`,
    `openStage`).
  - The gate is green on the patched harness: run 37533180890, and the freeze run 37539569712.
  - Deviation D2: the production change was committed locally while the gate ran, and pushed only after it was green.
- **PER-GAP EVIDENCE — PASS.**
  - Deterministic for the source as enumerated.
  - Known limits are stated in `gap-evidence-schema.md`. The outline fate lumps over-budget gaps into NOT_REACHED, there
    are no jamb or stroke geometry tuples, the pack covers the selected storey only, and the keys are pinned to chain
    order.
- **FRESH-SHEET GAP SET — PASS (below target).**
  - 14 projects drawn by lot from `892853e` (8 ARCHON, 6 DobreDomy). Attrition: 5 DobreDomy plans print no dimension
    chain; A01's failure record carries no plan digest.
  - 60 gaps on 9 read sheets: ARCHON 47, DobreDomy 13.
  - Sealed before any label.
  - Labels by blind AI sub-agents, **not human**: OPENING 44, OPEN 0, NOT_A_WALL_LINE 10, UNRESOLVED 6; κ 0.845.
  - These projects are excluded from future whole-house blinds.
- **DRAWN-GAP RULE — INSUFFICIENT_EVIDENCE, OFF.**
  - Rule: 25 upgrades, OPENING recall 24 / 44, false upgrades 1 / 10 [0.018, 0.404], 0 outcome-critical.
  - Adoption gate item 4 fails: 10 resolved negatives, 0 open sides.
  - Items 5 and 7 are uninformative, 6 is untested, and 10 is not established.
  - Known closure path (council A1): it can close recess, porch and loggia mouths up to 3.2 m, because no condition
    reads what lies behind a gap.
- **CONSTANT CONTROL.** 60 upgrades, 10 / 10 false, 0 outcome-critical.
- **DEVELOPMENT MATRIX — PASS.**
  - OFF reproduces 26 / 26.
  - ON changes one model (dom-w-zurawkach, 100.88 → 99.99 m², verdict unchanged). The change is not fully explained:
    a 0.89 m² corner leaves.
  - Decoy: 595 shared records, 0 differing.
- **GOZDZIKOWCACH.** Unchanged under ON. The 0.41 m gap is not taken (jamb ink 0.06); storeys not touched.
- **CYKLAMENACH.** Unchanged. REC-17 not weakened.
- **ORDER INVARIANCE — PASS (family A).**
  - Family A: 0 / 192 shuffles of copies, callouts, observations and registrations move a record.
  - Family B: the chain order moves the decomposition grid on 83 / 192 shuffles (`gridLines`, pre-existing, upstream).
- **NON-CIRCULARITY — PASS.**
  - Architecture gates: imports, vocabulary, frozen literals.
  - Every production mention of the option is in a fixed form.
  - M1–M6 all killed; limits stated (C5).
- **PERFORMANCE — PASS.** OFF +0.1 %, ON +1.5 % solver time; 0.2 ms and about 1.7 KB a record; RSS unchanged.
- **COUNCIL.**
  - A, B and C CONDITIONAL PASS; D CHANGES REQUESTED.
  - 1 P0 fixed: the research-isolation allowlist, red from the seal on.
  - 12 P1 fixed or stated (`post-review/resolution.md`).
- **PRODUCTION ADOPTION — NOT ADOPTED.**
- **BLIND ROUND 9 — NOT_RUN_BY_DESIGN.**
- **INHERITED ARM64 DEVICE PARITY — PENDING.** 005H's on-device check is the OWNER's.
- **OWNER APK — not published.** No production decision changed. The next OWNER APK will carry boundary evidence 1.2.0 /
  Evidence Pack 1.2.0.

**CI (closing).** Run 37546736072 (run 185) on `2f57f90`, the last content commit: green on attempt 1.
- 39 jobs pass, 2 skipped by design.
- The Android UI evidence gate passes. That is three greens in a row on the patched harness: runs 183, 184 and 185.

**Stage: PASS_BUILDPLAN_ANALYZER_005K_GAP_EVIDENCE_READY_FOR_COORDINATOR.**

## Where the floor-plan intelligence audit stands (STAGE BUILDPLAN-ANALYZER-005J)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005J_FLOORPLAN_INTELLIGENCE_AUDIT.md`. Evidence:
`stage-reports/artifacts/analyzer-005j/`:
- the opportunity map, the technology and licensing matrices, the floor-plan model audits and the VLM audit;
- the question corpus (coordinates and hashes only), the bake-off, the wall-model proof and the oracle replay;
- the training plan, the Android deployment matrix and server feasibility;
- the reuse map, the six-reviewer post-review and the recommendation.

**What exists.** Research only. `research/analyzer-005j/` holds the harness:
- a counterfactual synthetic question generator;
- the real-question builder;
- the VLM runners and the pre-registered scorer;
- two from-scratch wall networks and a micro-referee pilot;
- a WASM probe;
- an oracle replay of the frozen solver.

No production file, model, dependency, Evidence Pack format or APK input changed. No publisher pixel or model file is
in the repository; `tests/architecture/research-isolation.test.ts` (005J block) holds this.

- **DECISION SEAMS — PASS.** 52 seams from the code (12 P0). The P0 list is dominated by gap decisions. Both round-8
  first divergences are gap misreads (gozdzikowcach's porch + garage door read as one OPEN_SIDE; cyklamenach's window
  read as pattern).
- **FLOOR-PLAN OSS — PASS (none adoptable).**
  - ResPlan: DATA_CANDIDATE_WITH_COUNSEL (CC BY 4.0 vs CC BY-NC-SA 4.0 conflict, scraped listings, canvas units not
    metres).
  - fpvec-lab: one README, nothing published — REIMPLEMENT_FROM_PAPER.
  - MitUNet: non-commercial on several grounds — ARCHITECTURE_CANDIDATE_FOR_RETRAINING.
  - The only commercially clean training route is BuildPlan's own synthetic data, from scratch.
- **SMALL-VLM REFEREE — REJECT.**
  - With the same crops, prompts and closed enums (each arm on a different subset of one pool; matched subsets in
    `vlm-bakeoff.md` §8), SmolVLM2-500M in its deployable 64-image-token configuration is right on 45 % of answered
    questions, with 7.2 % confident-wrong; on the oracle's items 46 of 100 against the oracle's 138 of 141.
  - Moondream 0.5B is right on 46 % and Florence-2-base on 41 %.
  - In the shipped WASM runtime SmolVLM2 costs ≈ 17–20 s per question with a ≥ 1.9 GiB process peak, ≈ 7 min per median house.
  - The in-session strong model (blind) is right on 98 %, with 0 confident-wrong at 0.80: the questions are answerable.
- **WALL / OPENING MODEL — PASS_RESEARCH (challenger).**
  - UNet-lite (1.56 M, 6.25 MB ONNX) was trained from scratch on synthetic data only.
  - It reaches exterior-wall recall 0.91–1.00 on 7 ARCHON sheets.
  - It finds real openings when placed on the wall axis. That set is one-class and the placement comes from the truth.
  - Its real "say no" evidence is 7 questions with one confident miss.
  - It runs at 1.19 s per 864² frame in ORT-web WASM.
  - MiT-B0 is DEFERRED.
- **ROUTE-C PILOT — NEGATIVE ON REAL.** A whole-image classifier trained on synthetic questions only reaches 85 % on
  synthetic but 49.6 % on real, with 34 % confident-wrong.
- **ORACLE REPLAY — PASS_RESEARCH.** The frozen solver was re-run on the sealed evidence with an oracle gap witness.
  - Upgrading one 0.41 m drawn gap completes `dom-w-gozdzikowcach`'s footprint at −3.75 %; the verdict still fails on
    the storey count.
  - `dom-w-cyklamenach` is stopped by NO_CONTINUATION / TOO_LARGE.
  - A deterministic upgrade with no model is outcome-identical on every measured row. Nothing moves a verdict.
  - The storey count is the most frequent verdict blocker.
- **COUNCIL — six independent reviewers; A and F raised one P0 each (no replay; the rejection of NO_AI_YET did not distinguish it from the primary). The replay was run and F's P0 flipped the decision to NO_AI_YET; no P0 open, every P1 fixed or stated.**
- **Stage: PARTIAL_BUILDPLAN_ANALYZER_005J_CI_UI_EVIDENCE_RED.** No blind project consumed; round 9 not drawn; 005I production code not reopened.

**CI:** run 37514203211 on `d287aba`: 38 jobs pass, 2 skipped by design, 1 red. The red job is the Android UI evidence gate: `VerticalSliceDeviceTest.openStage` failed on both attempts, on different houses. The stage-sheet node lookup found a number of matches other than one, and Compose's failure-message path then tripped its thread check. `apps/` is byte-identical to `64b78b4`, where the gate passed. It is not fixed here because `apps/` is frozen in a research-only stage; a patch is proposed in the 005J report §N.

## Where the dimension topology and the boundary bake-off stand (STAGE BUILDPLAN-ANALYZER-005I)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005I_DIMENSION_TOPOLOGY_BOUNDARY_BAKEOFF.md`. Evidence:
`stage-reports/artifacts/analyzer-005i/`:

- architecture and baseline;
- the synthetic corpus record, mutation results, order invariance and performance;
- the development matrix and OCR regression;
- the post-review folder (five reviews and the resolution);
- the boundary bake-off (`boundary-bakeoff/`, research only);
- blind round 8 (draw, runs, verdicts, diagnosis and the two Evidence Packs).

**What exists.** Between pixels and metric evidence there is now a dimension-topology layer (`source-metrics`), and it
emits no building dimension:

- ink a crossing mark owes to printed numerals along the line is not a tick (`TEXT_INK`);
- every label is given every line it could belong to, with the page side of its ink and the sheet's own side
  convention, and neighbourhoods of competing labels are assigned exactly, refusing ties;
- parallel lines form axis groups with nesting relations;
- `planExtent` keeps an unread short end span the drawing states, and lets walls only refute a framed side, making the
  frame weak.

All of it is in the metric evidence 1.7.0 / 1.8.0 and its hash, and in the Evidence Pack 1.1.0 (`07b-dimension-topology`).

- **PARALLEL DIMENSION AXES — PASS.** Axis groups with distinct members, separations, `SUBDIVIDES` / `CONTAINS` /
  `OVERLAPS` and aligned ends, canonical in line order.
- **TEXT / TICK SEPARATION — PASS.** Both sides label ink → REJECTED, one side → at most QUESTIONABLE; a stroke reaching
  the line keeps its class; numerals printed along the line only.
- **GLOBAL LABEL BINDING — PASS.** Exact per neighbourhood, canonical, AMBIGUOUS bound to nothing; work-bounded (an
  over-bound neighbourhood is a recorded gap) with a heartbeat. On the development sheets the largest neighbourhood is
  7 labels.
- **SHORT END SPANS — PASS.** Kept when ticked and labelled, or when a neighbouring line ends there; every keep or trim
  is recorded. Known limit: A7 (an unlabelled one shorter than two walls is still trimmed).
- **EXTENT REFUTATION — PASS.** Two walls running past a framed side move it only to where a dimension line ends,
  otherwise DOWNGRADED; either way the frame is weak; outer-total sides are never asked.
- **OCR 005H REGRESSION — PASS.** Every OCR token and numeric lattice on 24 development rows byte-identical to 005H.
- **DOM-POD-JARZABEM — FIXED, still ALGORITHMIC_FAIL.** The old first bad decision (label ink as ticks → greedy
  binding → end-stub trim) is gone: it completes, 1 body, 191.0 m² (−11.88 % of 216.76). New first bad decision
  BODY_RELATION: a recessed entrance strip left unbuilt.
- **DOM-W-ARKADIACH — PASS, not regressed.** −0.49 %, model identical to the blind run.
- **DEVELOPMENT MATRIX — PASS.** 24 rows, no verdict or verdict condition changed, 20 models byte-identical; four
  movements explained:
  - jarzabem: the target fix;
  - e-OZE: +1.57 %, now CONFIRMED where 005H REPLACED;
  - morelach: −2.17 %, fewer openings;
  - helikoniach: footprint unchanged, fewer openings.
- **BOUNDARY BAKE-OFF — PASS_RESEARCH.**
  - Line providers add 0.00 m of ink-supported exterior wall beyond source-cv on all 7 real houses.
  - MobileSAM's box mask adds +0.005 mean IoU over the box it is prompted with, and brings false evidence.
  - The documented boundary failures are interpretation, not perception.
  - BEST_BOUNDARY_CANDIDATE **NONE**.
- **DEEPLSD — REJECT.** It adds no supported coverage and adds distractors (up to 27.8 m per house). Its LSD step is
  AGPL-3.0+, its weights come from an unofficial mirror, its refiner carries a research-only, patent-noticed library
  and is not reproducible, and it would cost ≥ +81 % of the APK.
- **ELSED — DEFER.** Apache-2.0, 13 ms, adds nothing on real plans, gains only on a 45° bay. Revisit only if oblique
  facades enter the development set, by porting the algorithm — never by packaging OpenCV.
- **MOBILESAM — REJECT.** The box mask is the box (+0.005 IoU, sign fragile). It has 15 false gap bridges against 7 for
  source-cv, inherits metric defects, would cost +93 % of the APK, and its training data carries a research licence.
- **RESEARCH / PRODUCTION ISOLATION — PASS.** `tests/architecture/research-isolation.test.ts`: no production source,
  runner, build script, manifest or Gradle file names or imports research; no checkpoint is tracked; the APK carries
  no research asset.
- **LICENSING — PASS (research).** Code, weights and data split per provider, with refine-path and tooling licences;
  nothing redistributed.
- **POST-IMPLEMENTATION COUNCIL — PASS after fixes.** Five reviewers, no P0, six P1, all fixed and held by tests.
- **BLIND ROUND 8 PROJECT 1 (`dom-w-gozdzikowcach`) — ALGORITHMIC_FAIL.** `PLAN_RESOLUTION_INCONCLUSIVE`, 105.47 vs
  132.52 m²; metric CONFIRMED and extent right. FIRST_BAD_DECISION **BODY_RELATION**: a recessed entrance porch
  between two wings, merged with the garage door into one 7.76 m OPEN_SIDE, leaves the hall and stair out.
- **BLIND ROUND 8 PROJECT 2 (`dom-w-cyklamenach`) — ALGORITHMIC_FAIL.** `PLAN_RESOLUTION_INCONCLUSIVE`, 49.20 vs
  92.48 m²; metric CONFIRMED and extent right. FIRST_BAD_DECISION **BOUNDARY**: window glazing next to a textured
  terrace read as a pattern, and the 40 m² living-room block's completion rejected as NO_CONTINUATION.
- **INHERITED ARM64 DEVICE PARITY — PENDING.** No phone result was supplied; the 005H self-test is unchanged in the app.
- **Stage: PARTIAL** (`PARTIAL_BUILDPLAN_ANALYZER_005I_BLIND_8_BOUNDARY_INTERPRETATION_FAIL`). Not patched after the
  draw. Both round-8 families join the development set. Disclosed in the blind README: round 8's exclusion swept only
  round 7's linked families; the next round should sweep every development page's links.

**CI:** run 169 (`37464801271`) on `869cb01` (PRE_HOLDOUT_8_SHA) green. **Final CI:** run 172 (`workflow_dispatch`, id 37474671669) on `a7f009a` — green at the first attempt (41 jobs, 40 green, `preview-latest` skipped by design). **OWNER APK:** `owner-preview-latest/BuildPlan-owner-preview.apk`, versionCode 1172, 39.4 MB (+11 KB: the topology code), sha256 `70b4ff90aa4f5170a334377fc17e1a1a3ea84b9d6c45cd8e92a73b685f4df0b5`, arm64-v8a only, the same five `.so`, preview signer `6e48fac4…`, model `9ef676d6…` and WASM `3398c10d…` unchanged, no research asset; verified from the downloaded file (report §T).

## Recommended technical next step

**For the analyzer line (after 005P): return to the coordinator.** Report §Q.

**NEXT: the walled envelope reconciled with a STRONG printed chain extent (`plan-decomposition` only).** When the
long-band box falls short of a STRONG DIMENSION_CHAIN_EXTENT whose printed sub-chain boundaries fall on the missing
strips (krasnokwiatach: 1610 = 430 + 780 + 400, box = the 780 strip), offer the chain-bounded strips as envelope
candidates judged by their walls and openings instead of "nothing is built", and keep the outer face instead of
snapping inward by a wall thickness (glogownikach's −8.04 %).
- TOPOLOGY_BOUNDARY is the largest failing root on the 44 rows (10 of 26) and the first bad decision of blind 11 #2
  and blind 10 #2, both at a correct scale.
- Out of reach of such a rule and to be said so: akebiach's uninked S face. Keep 005N compound-facade / open-side
  safety and 005L storeys; own preregistration, development material, fresh blind.
- Recorded, not chosen: CHAIN_CORRECTED values never anchor or measure (murajach, gozdzikowcach); a registration's
  own anchors as citations (005P J-1); ranking that tells "no evidence" from "agrees".

005Q is not self-started. The 005O recommendation (plan resolution reads through the ensemble) is answered by 005P (N1a, not M1).

**For the analyzer line (after 005O): return to the coordinator.** Report §O.

**NEXT: 005P — plan resolution reads its statements through the ensemble that already exists (M1: a statement whose
confident readers of the same ink disagree states nothing as printed), with its own freeze and a fresh blind round.**
- Measured in 005O: the incumbent's as-printed value is wrong on 55.5 % of the real labels it states; M1 removes 250
  of 372 stated-wrong values (1 correct lost), is image-free (latency within noise), builds `dom-w-glogownikach` at the
  correct scale and changes no known-good model (44 development cases, 0 false-confident scale).
- To decide there, not here: which of the view's five consumers it feeds — the resolver's ranking (`dom-pod-jarzabem`
  switches copy, with changed open-side/terrace semantics) or only the conflict triggers (`rarytasy-eoze`'s path changes).
- Not M2/M3 (adverse refusal reason on kosacce-area-alone), not M1b (no gain over M1), not a geometry kernel (no
  bottleneck), not PDF.js (not on the failing path).
  Recorded, not chosen: murajach's orientation decision (M4-diag), the legacy chain binding, akebiach's pier extraction.

005P is not self-started. The 005N recommendation (OTHER_MEASURED_RESIDUAL: scale from printed dimensions) is answered by 005O.

**For the analyzer line (after 005N): return to the coordinator.** `stage-reports/artifacts/analyzer-005n/recommendation.md`.

**NEXT: OTHER_MEASURED_RESIDUAL — the plan's scale from its printed dimensions (METRIC).**
- Blind round 10 #1 (`dom-w-glogownikach`): two label misreads (541 → 501, 870 → 810) state a second scale against
  the corroborated one, and plan resolution refuses. Blind round 9 #1 (`dom-w-murajach`), with its garage now in the
  plan: 5 labels read on 79 dimension lines, no independent scale.
- Not FIX_PLAN_RESOLUTION (the resolver refuses correctly between two stated scales), not REC-17, not PDF.js (raster
  plans with legible labels), not a wall model (walls are read). EXTENT (blind 10 #2) is the second residual.

005O is not self-started. The 005L recommendation (FIX_RECESSED_ENTRANCE_BODY_RELATION) is done by 005N.

**For the analyzer line (after 005L): return to the coordinator.** `stage-reports/artifacts/analyzer-005l/recommendation.md`.

**NEXT: FIX_RECESSED_ENTRANCE_BODY_RELATION.**
- The first bad decision on blind round 9 #1 (`dom-w-murajach`) and on blind round 8 #1 (`dom-w-gozdzikowcach`) is
  the same. A recessed entrance next to a garage door on the front line is read as one wide mouth, so the house body is
  not enclosed and the garage is left outside it.
- On murajach this is upstream of every storey decision. 005L's storey work neither caused it nor could fix it.
- FIX_PLAN_RESOLUTION has two roots, and this is one of them. REC-17 and PDF.js vector evidence are not what failed.

005M is not self-started. The 005K recommendation below (FIX_STOREY_COUNT) is done by 005L.

**For the analyzer line (after 005K): return to the coordinator.** `stage-reports/artifacts/analyzer-005k/recommendation.md`.

**NEXT: FIX_STOREY_COUNT.**
- On the 14 fresh 005K projects, the upper storey is not stacked (`NO_MASS_REACHES_UP`) first on A01, A06 and A07, and
  co-first with the footprint on D00.
- A06 and A07 pass every other predicate.
- Storeys are also the most frequent verdict blocker in the development matrix.

The drawn-gap rule stays OFF (INSUFFICIENT_EVIDENCE). A successor needs:
- a sealed set with ≥ 30 negatives, including open sides, drawn by a pre-declared stratified protocol;
- the recess-mouth closure path closed first.

The wall model stays the challenger: the fresh set found no false bridge that matters, so it gives no veto target.

The 005J recommendation below is superseded by this one, subject to the coordinator.

**For the analyzer line (after 005J): return to the coordinator.** `stage-reports/artifacts/analyzer-005j/recommendation.md`.

**PRIMARY_NEXT: NO_AI_YET — BUILDPLAN-ANALYZER-005K: gap evidence records + sealed fresh-sheet gap set +
deterministic drawn-gap upgrade.**
- Per-gap Evidence Pack records: stable id, `linePx` + `axisPx`, crop rectangle and hash, pre-override signature,
  strokes, ink fraction.
- A sealed set of gaps from fresh sheets: drawn by lot, at least one other publisher, labelled before any rule or model
  runs, with a constant control beside every gate.
- The deterministic upgrade (drawn evidence inside the wall band; BLANK and phantom stretches excluded):
  - measured on the development matrix OFF / ON and on the sealed set;
  - shipped only if its false upgrades are bounded.

**SECONDARY_LATER: TRAIN_BUILDPLAN_WALL_MODEL as the challenger,** only if the sealed set shows deterministic false
upgrades that matter and that the model refuses.

**The coordinator also decides:**
- the order against 005I's PATH B (PDF.js), which reaches only 2 of 26 development and round-8 sources;
- the deterministic verdict blockers the replay names: the storey count (most frequent), REC-17 / TOO_LARGE
  (cyklamenach), and the recessed-entrance relation (jarzabem).

OWNER: run "Test zgodności odczytu wymiarów" on the arm64 phone.

The 005I recommendation below (PATH B) is superseded by the 005J recommendation, subject to the coordinator.


**For the analyzer line (after 005I): return to the coordinator.** No boundary provider earned ADOPT_NEXT, so by the
005I brief (§59) the route is **PATH B — the PDF.js vector-document evidence pilot**. ELSED stays DEFER.

The analyzer's measured failures after 005I are boundary interpretation, not perception and not dimension topology.
They are the resolver's next inputs whichever path is chosen, and all of their evidence is already in BuildPlan's own
observations:

- recessed entrances between wings (blind-7 #1, blind-8 #1);
- glazing against textured fill, and an interior junction read as separating (blind-8 #2).

OWNER: run "Test zgodności odczytu wymiarów" on the arm64 phone.

The 005H recommendation below is answered by 005I (dimension topology on parallel chains).

**For the analyzer line (after 005H): return to the coordinator.** `stage-reports/artifacts/analyzer-005h/recommendation.md`:
1. keep the recogniser and the P2 rule as they are;
2. OWNER: run "Test zgodności odczytu wymiarów" on the arm64 phone (closes ARM64 DEVICE PARITY);
3. next analyzer stage: dimension topology on parallel chains — label-to-line binding between an overall line and its
   inner chain, label ink taken for ticks, and the extent's end-stub trim (blind round 7 #1 is the input);
4. then the PDF.js document-evidence pilot (005G), which this brief deferred.

The 005G recommendation below is answered by 005H: the recogniser is integrated as specified.

**For the analyzer line: BUILDPLAN-ANALYZER-005H — external numeric recogniser ensemble.**
- **What it is:** PaddleOCR PP-OCRv6 tiny (official ONNX, SHA-256 `9ef676d6…`) on ONNX Runtime Web (WASM) inside the
  existing analyzer bundle.
- **How it is used:** as a second, image-only candidate source in the numeric lattice with a stability bracket; the
  metric resolver still decides.
- **Specification:** files, interfaces, tests, Evidence Pack additions, CI gates and the version/hash contract in
  `stage-reports/artifacts/analyzer-005g/integration-map.md`.
- **First gates:**
  1. bit-identical per-label outputs on the x86_64 emulator and the OWNER's arm64 phone;
  2. the synthetic regression;
  3. existing gates with the recogniser off (unchanged) and on (every hash change explained);
  4. a fresh blind protocol.
- **After it:** PDF.js document evidence (PILOT).

The 005F recommendation below is answered by 005G: the glyph classifier's confident misreads at the right count are
the defect an external recogniser removes on the same crops (`ocr-bakeoff.md`).

**For the analyzer line: return to the coordinator with the glyph classifier's confident misreads at the right digit count as the next stage's input** — blind round 6's first bad decision (`dom-pod-milorzebem`, `648` read `608` SUPPORTED) and the reason modrzewnicy stays unread (`2590`'s `9` read `4` in every four-cell cut), the same failure in the matcher on small, condensed digits after 005F's count fix (report §AA, §AH, `artifacts/analyzer-005f/holdout/`, `evidence/blind-*`). Both round-6 families join the development set; `dom-w-helikoniach`'s attic-plan scale and ground outline faces are recorded for the stage after. A further claim needs a new blind draw on a new frozen SHA.

The 005E recommendation below is addressed in 005F as far as the count and the envelope go: modrzewnicy's overall is cut at the right count (its value is still misread) and Morelach passes; see "Where glyph counts and the envelope stand".

**Superseded (005E): return to the coordinator with the BUILDPLAN-ANALYZER-005E round-5 defects as the next stage's input**. The numeric reader cuts a condensed overall label into too few glyphs and reads a two-glyph misread as SUPPORTED (`dom-w-modrzewnicy`: `2590` in three cells, `1950` → `1410`). On a right scale, the envelope's box stops inside the chain extent and an attached bay is not built (`dom-w-morelach`, −11.54 %) (report §Z–AC, `artifacts/analyzer-005e/holdout/`, `evidence/blind-*`). Both families join the development set; a further claim needs a new blind draw on a new frozen SHA.

The 005D analyzer recommendation below (the round-4 overall labels misread outside the bounded readings) is addressed in 005E: both round-4 houses now take the printed scale generically; see "Where the numeric reader stands".

**Superseded (005D): return to the coordinator with the BUILDPLAN-ANALYZER-005D round-4 ARCHON defect as the next stage's input** — the overall dimension label is misread with the printed value outside the reader's bounded readings (`dom-w-dabecjach`: `1580` read `1501`, a second misread `850` → `810` agreeing with it; `dom-w-tunbergiach`: `1173` read `1117`), and the metric layer then confirms the wrong scale or keeps it in a tie (report §AA–AD, `artifacts/analyzer-005d/holdout/`, `evidence/blind-*`). Both families join the development set (now fifteen rows); a further claim needs a new blind draw on a new frozen SHA.

The 005C analyzer recommendation below (the round-3 overall chain split by a spurious tick) is addressed in 005D — fixed in the metric layer, honestly unresolved downstream (`PLAN_RESOLUTION_INCONCLUSIVE`); see "Where dimension-chain integrity stands".

**Superseded (005C): return to the coordinator with the BUILDPLAN-ANALYZER-005C round-3 ARCHON defect as BUILDPLAN-ANALYZER-005D's input** — the overall-dimension chain on a dimensioned plan copy: a tick read where none is drawn splits it, the italic `1035` is read `1055` on the partial segment, and the wrong sheet scale (2.46 cm/px where both printed overall dimensions agree on 1.86) refuses the true vertical overall and lets interior chains frame the plan (`dom-w-azaliach`; report §Z). A fix is held to every development row (now thirteen, with `dom-w-azaliach` and `galaktykaI`) and a further claim needs a new blind draw on a new frozen SHA.

The 005B analyzer recommendation below (the walled outline on a side of openings) is done in 005C; see "Where the opening-aware envelope stands".

**Superseded (005B): return to the coordinator with the BUILDPLAN-ANALYZER-005B holdout defect as the next stage's input.**
- **The defect.** The plan's walled outline (envelope and bays) is taken from long wall bands, and a side of the
  building that is mostly openings (a garage door between piers, a glazed front) has none:
  - on `dom-w-modrzykach` the envelope stops at an interior wall (2.02 m of 11.60 m);
  - on `dom-w-zurawkach` the garage wing is never proposed as a bay;
  - on `willa-miranda` (development) the garage floods the same way, behind a partial wall witness that also lets
    an interior chain frame its depth.
  On both blind houses the metric layer 005B rebuilt is right: orientation, independent scale and printed extent.
- **How a fix is judged.** It is held to all ten development rows (005B's eight and the two round-2 families), with
  no regression; a further claim of generality needs a new blind draw on a new frozen SHA.

The 005A analyzer recommendation (upside-down overall labels, circular chain corrections, interior extents) is done
in 005B; see "Where metric truth stands".

**For the integration line: the OWNER's visual review of BUILDPLAN-INTEGRATION-004A on the phone** (`owner-preview-latest`, run 80 / `f6b8a92`, `versionCode 1080`, `0.80.0-preview`, arm64-v8a, SHA-256 `3390aafd…`; the checklist and questions in the 004A report), then a bounded fix of only what the phone and the answers show. Costs stay a named boundary, documents are not started, and nothing is merged to `main`, until the coordinator decides.

The 003C recommendation of the first session (finish the UI part once Impeccable is available) is done. The 003B recommendation below is superseded for the integration line.

**For the integration line: BUILDPLAN-INTEGRATION-003B — the owner's phone
check of the three presentation modes** (the 003A report's OWNER checklist),
then a bounded FIX of only what the phone shows. Build the APK from
`integration/unified-buildplan-presentation-v1` (Actions → BuildApp CI → Run
workflow on that branch → artifact `buildplan-model-preview-apks`).

**On the source branch: the BUILDAPP-03Y2G owner phone gate** (still open after 03G; the
`preview-latest` APK carries schema 1.6.0 and the same buildings).

1. Install `BuildPlan-Preview-arm64.apk` from the `preview-latest`
   prerelease.
2. Analyse the Rarytasy link with "Analyzer: Local".
3. Send back the hashes. If it fails, send the diagnostics bundle.
4. Re-run Marcówki (steps in the 03Y2G report).

If the phone confirms the missing-plans hypothesis, what the phone downloads
and a small-rendering plan reader come next, held to both houses' gates. If
the phone runs short of memory, the one lever is the callout reader's render
cache (`packages/source-metrics/src/callouts.ts`). Deploying the 03Y1 service
is not required.

**Deferred** until that gate closes, in the orchestrator's sequence:
**BUILDAPP-03Z — Interior Topology + Semantic Completion** — declared
interior junctions instead of partitions trimmed 15 mm short (the 35
INTERIOR gaps the closure audit reports), the stair against its walls and
its void (0.44 m³ shared with the ground ring wall today), guarding along
the stair and the void, and the finish regions the analyzer does not read
yet (the ground-storey side bands, the rear gable panel, the attic timber
panel). **BUILDAPP-04** comes after 03Z. The five 03X reader items (door symbols,
rooflight callouts, terrain datum and roof build-up from the section, room
numbers, elevation extents on more than one view) remain open and feed the
same ledger.

The earlier recommendation stands behind those, now largely built:

**BUILDAPP-04 — Camera-aware Source-View Verification + Semantic Repair Loop.**
The three things BUILDAPP-03 leaves on the table want the same tool. The roof
is one gable because nothing decomposed the massing into wings; 63 observed
openings are unexplained because nothing looked back at the drawing to ask what
they were; the facade members have no depth because no view was ever solved for
a camera. A verification pass that renders the candidate into a source view and
reasons about the DIFFERENCE — rather than measuring the agreement once, as the
current projection audit does — turns each of those from a hole into a repair.

Two things would make that loop's job materially easier and can be done
alongside it: a **live vision pass** (the provider path is complete and a key is
all it needs), and **multi-wing massing** in the solver, which is the single
largest source of the completeness gap above.

### Standing engineering items, unchanged by this stage

Owner visual review of the preview APK — committed at
`stage-reports/artifacts/android-preview/BuildPlan-Model-Preview-arm64-v8a-debug.apk`,
now the BUILDAPP-03M-FIX build — remains outstanding; because no GPU path can be
executed in the build environment, a further FIX stage should be assumed likely
rather than exceptional. That assumption has already paid once: BUILDAPP-03M-FIX
exists because the owner's review found the automatic candidate drawing nothing
but its roof.

Guarding: a balustrade that follows a stair's own path (rather than a straight
run) and an upstand along a slab hole's edge. The stair is a real staircase and
the void a real hole, but neither carries the guarding a built stair must have,
and the attic plan draws a line along the void's north and west edges. Both are
generic capabilities provable on a non-Marcówki building first. After that,
unchanged from BUILDAPP-00A: topology-aware plan editing (`moveJunction` /
`moveWallWithNeighbours`) and rooms derived from the resolved wall topology.

## Where the source-role guard stands (STAGE BUILDPLAN-ANALYZER-005R-ROUTER)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_ROUTER_SOURCE_ROLE_GUARD.md`. Evidence:
`stage-reports/artifacts/analyzer-005r-router/`. Harness and staged N1: `research/analyzer-005r-router/`.

- **Production is unchanged** (freeze IDENTICAL). Interior visualisations still reach the facade extractors through
  `analyze.ts:164`; measured on 37 development rows, the 15 893 facade observations on 403 perspective frames change no
  model, no metric evidence and no camera — the damage is to evidence and provenance (graph, ledger), not geometry.
- **N1** (orthographic facade extractors only on orthographic frames) is staged, with its tests, in
  `research/analyzer-005r-router/n1-staged/`. It is **not** a scene classifier and not a 3D improvement. It failed
  three preregistered predicates for reasons that look benign but were found after unsealing; adopting it needs a new
  preregistration and a fresh blind.
- **Still open:** the vision path requests facade decomposition on perspective renders (off by default;
  `ANALYZER_VISION=live` in `apps/analyzer-api`); scene truth does not exist; publisher text sits at HEAD in 35 sealed
  `source-package.json` files of earlier stages and in 005R history (OWNER decision, nothing rewritten); earlier
  DobreDomy use is OWNER_DECISION_PENDING.
- Gates: typecheck, build, e2e 47/47 green; `npm test` 2584 passed with two `WorkerExecutor` timeouts under replay load,
  63/63 when rerun alone. CI: green on the last content commit `f3e3606` (run 38754629214, 39/2); on the report-only
  commit after it the Android UI evidence job failed twice on the known Compose `openStage` race (run 38759573725, attempts
  1–2, one rerun used) — not this stage's code, recorded rather than retried further.

## Where projection-aware facade routing stands (STAGE BUILDPLAN-ANALYZER-005R-ROUTER-N1-ADOPT)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_ROUTER_N1_ADOPTION_GATE.md`. Evidence:
`stage-reports/artifacts/analyzer-005r-router-n1/`. Harness, audit and preregistration (`dc9f735`, addenda A–C):
`research/analyzer-005r-router-n1/`. Branch `analyzer/visual-source-projection-guard-adoption-v1`.

- **Production change (one policy):** `readsAsFacade(roles)` in `packages/source-vision/src/tasks.ts` routes the
  deterministic facade extractors (`source-analyzer/src/analyze.ts`), the `FACADE_DECOMPOSITION` vision task
  (`tasksForRoles`) and the vision apply boundary. A perspective render, interior or exterior, stays a declared frame
  (cameras still solve from its raster) but carries no facade observation, only a named `NOT_ATTEMPTED` refusal.
  Elevations are never refused. No enum, schema, role, geometry, OCR or UI change.
- **Measured:** 37 ARCHON DEV rows — models 23/23 and typed refusals 14/14 identical, orthographic evidence identical,
  metric and candidate content identical on 23, graph diff fully accounted (0 unexpected), deterministic under reversal
  and shuffle; 18 camera rows — 67/67 cameras identical, 2 286 false `USED_AS_CORROBORATION` records gone, 0 added;
  vision path closed (mock live provider, 2 vision mutants); 9/9 mutants; Node 22 and Node 18 focused suites green;
  BLIND_13 (round 13, `dom-w-jasminowcach`, `dom-przy-skwerze`) PASS 2/2.
- **Not claimed:** no scene classifier, no interior/exterior truth (`HUMAN_TRUTH: NOT_RUN`), no exterior detector,
  no 3D change; ARM64 physical PENDING; no APK.
- **Open (disclosed):** analyzer version labels unchanged although the graph and its hashes change on pages with
  renders; `apps/web/src/sample-observations.json` still shows facade observations on a perspective frame;
  `npm test` / `npm run e2e` not run locally (FAST CI budget) — the one CI run on the final head is decisive and is
  reported in the closing handoff.

## Where exterior evidence stands (STAGE BUILDPLAN-ANALYZER-005R-EXTERIOR)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_EXTERIOR_TRUTH_JSON.md`. Code, preregistration, contract, ledger
manifest and results: `research/analyzer-005r-exterior/`. Branch `analyzer/exterior-scene-feature-evidence-v1`.

- **What exists:** a research JSON contract `research.exterior-proposals.0.1` (closed keys; four separate channels —
  publisher structure, pixel interpretation, orthographic technical confirmation, reviewer adjudication; statuses
  derivable from anchors; SOURCE_EXACT never from a perspective; corroboration only by a same-class technical anchor of
  the same edition) and a deterministic router B1 that emits it from already-local, hashed inputs. No production code.
- **Measured (truth = publisher structure + technical text + production features; not human):** GARAGE_ENCLOSED
  present in 9 editions and absent in 5 by the publisher's own spec sheet (plan schedule, printed area, door spec — the
  same page as the claims, so consistency, not independent evidence); TERRACE corroborated in 6 by B1's preregistered
  rule, of which 2 survive the post-audit strict recount; 10 recesses / attached roofs kept
  UNKNOWN_ASSEMBLY with alternatives; scene role decided for 33 of 71 frames, the rest abstain; 0 interiors routed
  exterior; look-alike traps (vestibule ≠ carport, navigation ≠ claim, scan columns ≠ columns, slab ≠ pergola) hold.
- **Not supported / not measured:** pergola, carport, entrance canopy, columns, balcony, loggia, railing, large glazing
  have no technical corroboration (pergola, canopy and columns have no technical channel at all); feature visibility on
  renders is NOT_MEASURED (19/19 abstain); whether the production model has the garage door is NOT_MEASURED; ARM64 not
  measured.
- **Open (unchanged, disclosed again):** analyzer version label `1.1.0` and the stale
  `apps/web/src/sample-observations.json`; a paired migration + test is proposed in the report §K for the next
  authorized production change.
- **Next bounded step (recommendation only):** an independent-evidence stage — a local OWNER spot review of feature
  visibility on the 5 routed exterior renders and 14 elevations (≈ 60 items, prepared without showing any image to a
  model) — before any 005S or detector work.



## Where the OWNER truth pack stands (STAGE BUILDPLAN-ANALYZER-005R-EXTERIOR-OWNER-TRUTH-PACK)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005R_EXTERIOR_OWNER_TRUTH_PACK.md`. Pack, preregistration, README for the
OWNER and tests: `research/analyzer-005r-exterior-owner-review/`.

- Exists: a local review page with a 60-question queue (26 priority), phase-1 blind answers, a seal, a phase-2 technical
  cross-check, deterministic export/import validated by one shared core (`tool/review-core.js`, also run by Node), an empty
  labels template and a SYNTHETIC example. Nothing labels anything automatically.
- Does not exist: any OWNER answer (HUMAN_TRUTH NOT_RUN), any accuracy (NOT_MEASURED), any transfer of the private image
  cache to the OWNER (the OWNER saves public images themselves; byte identity is checked locally by SHA-256).
- Next: the OWNER's priority batch; evaluation only as a separate, preregistered stage that accounts for one reviewer, small
  sample and correlated variants.


## Where technical openings stand (STAGE BUILDPLAN-ANALYZER-005S-N1-TECHNICAL-OPENINGS)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005S_N1_TECHNICAL_OPENINGS.md`. No production change: the opening
pipeline (plan gap + printed callout for position/width, rendered elevation for sill/head) is unchanged, because no
development row showed a source-provable mis-placed or omitted opening that a registered orthographic elevation could fix.
The replay harness `research/analyzer-005s-openings/replay-reconstruct.ts` re-runs only the v2 solver on sealed N1 rows.


## Where public technical PDFs stand (STAGE BUILDPLAN-ANALYZER-005S-N2-PUBLIC-TECHNICAL-PDF-GATE)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005S_N2_PUBLIC_TECHNICAL_PDF_GATE.md`; preregistration, ledger and a
source-contract check: `research/analyzer-005s-technical-pdf/`. Verdict `NO_USABLE_PUBLIC_TECHNICAL_PDF`, no production
change. For the three preregistered development editions (`m168264238cc55`, `m43d25c0636969`, `m84f2903cb8e14`) and the
OWNER example (`m3ea28300f9b3e`, isolation only) the publisher links the project-card PDF only through an e-mail lead form;
the unlinked print endpoint was not used, so no PDF byte was read and no opening changed.


## Where preview-first stands (STAGE BUILDPLAN-ANALYZER-005T-PREVIEW-FIRST-V1)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005T_PREVIEW_FIRST_V1.md`; cases and hashes: `research/analyzer-005t-preview-first/`.
Branch `analyzer/005t-preview-first-paddle-binding-v1` from `f055528`. Verdict `PARTIAL_PREVIEW_FIRST`.

- **Production change (one rule):** exterior windows and doors are framed inside the wall the solver read
  (`frameWithinWall`, `packages/reconstruction/src/v2/emit.ts`). The solver accepts walls from 0.15 m, the model's default
  frames reach 0.20 m (window) / 0.22 m (door): a house read with thinner walls was refused at its first window. Where the
  default fits nothing is emitted, so built models are unchanged by construction. No gate, validator, OCR or contract changed.
- **Measured:** development row A01 (`m60124f28f071a`, formerly `MODEL_EMISSION_FAILED`) now completes canonically —
  model `4ced0179…`, scene `22871168…` (107 meshes), replay byte-identical, closure DEGRADED (14 exterior joint findings).
  A00 (`PLAN_RESOLUTION_INCONCLUSIVE`) unchanged and not preview-eligible (only the published footprint picks its reading).
  Controls Marcówki, Cieszynianki, Rarytasy G2E, Jabłonki: 4/4 model hashes identical. Targeted typecheck and 492 tests green.
- **Not built:** no `APPROXIMATE_PREVIEW` class, no result/protocol/Android change; PaddleOCR binding not entered (neither
  case stops in OCR). `ANDROID_VISUAL_NOT_RUN`; CI, holdout and APK NOT_RUN; solver version label not bumped.
- **Next (recommendation):** `dom-w-gozdzikowcach` `placeChimney INVALID_COMMAND`, the other emission-stage refusal.


## Where the second emission refusal stands (STAGE BUILDPLAN-ANALYZER-005T-N2)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005T_N2_CHIMNEY_RECOVERY_AND_MODEL_WARNINGS.md`; diagnosis:
`research/analyzer-005t-n2/`. Branch `analyzer/005t-n2-chimney-recovery-warnings-v1` from `987a354`. Verdict
`NO_SAFE_CHIMNEY_RECOVERY`, zero production change.

- `dom-w-gozdzikowcach` (`placeChimney chimney-0`, height 0) has no roof at all: no ridge datum was read, so no main roof
  and no registered elevation; the chimney had no top. Recovering it would give a roofless two-storey box (diagnostic
  model `9ab62e9e…`, 0 roofs) of a house printed with a 40° gable; the refusal stands. Blocking seam: the ridge datum
  (`levels.topDatum`) when only the publisher's pitch and building height are known — a roof-solver stage, not a chimney fix.
- A01 warnings are correct in production (6 of 9 `LIMITING`; Android shows „Model gotowy z ograniczeniami”); the 005T-V1
  research tally and report line that said none were limiting are corrected.
- Control `rarytasy-g2e` identical; 18 targeted tests green. CI, APK, Android visual review NOT_RUN.


## Where the approximate roof datum stands (STAGE BUILDPLAN-ANALYZER-005T-N3)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005T_N3_ROOF_DATUM_RECOVERY.md`; preregistration and results:
`research/analyzer-005t-n3-roof/`. Branch `analyzer/005t-n3-roof-datum-recovery-v1` from `ae63f12`. Verdict
`SAFE_ROOF_DATUM_RECOVERY_REAL_3D` (approximate visual preview; OWNER visual NOT_RUN).

- **Production change (one rule):** without a printed section ridge, a GABLE the page specifies takes an approximate
  ridge R = top floor + printed knee wall + half span · tan(printed pitch), accepted only if the published building
  height leaves a plausible terrain + build-up (0.05–1.78 m); it feeds the roof and the top storey only, is labelled
  `ASSUMED_FOR_RENDERING` (roof `SOURCE_DERIVED`, never EXACT), and adds the LIMITING warning `APPROXIMATE_ROOF_DATUM`
  (`packages/reconstruction/src/v2/roof-datum.ts`). A printed ridge always wins; HIP/FLAT/UNKNOWN are never routed here.
- **Measured:** `dom-w-gozdzikowcach` (`m79923e950094d`) refused → COMPLETED: 40° gable, ridge 7.936 m, model
  `a612a399…`, scene `50002e00…` (162 meshes), round-trip and replay verified, 0 exterior joint errors, 3 LIMITING
  warnings. Controls g2e, Cieszynianki (HIP), Marcówki, A01: 4/4 model hashes identical. 39 targeted + 111
  architecture tests green; typecheck green.
- **Unknown:** the attic floor (2.80 m convention), terrain and eave build-up; chimney top (existing convention, ASSUMED).
  No quantities or costs from this geometry. CI, APK, Android visual review NOT_RUN.


## Where the owner's two-house visual APK stands (STAGE BUILDPLAN-OWNER-005T-TWO-HOUSES-VISUAL-APK)

Report: `stage-reports/STAGE_BUILDPLAN_OWNER_005T_TWO_HOUSES_VISUAL_APK.md`. Branch `owner/005t-two-houses-visual-apk-v1`
from `c4618749`.

- The phone ships, first in its list and offline, `jarzmianki-005t-visual` (`m60124f28f071a`, model `4ced0179…`) and
  `gozdzikowce-005t-visual` (`m79923e950094d`, model `a612a399…`): the sealed pipeline models, pinned by SHA-256 in
  `packages/candidates/src/owner-005t/`; their scene bytes equal the pipeline's (`22871168…`, `50002e00…`). The five
  earlier scenes are unchanged. Subtitles say MODEL ORIENTACYJNY — nie do kosztorysu.
- `-PvisualReview=005t` builds a side-by-side test app `com.buildplan.preview.visual005t` („BuildPlan 3D – test”);
  without it the app is unchanged. One local build: arm64 APK `26203a60…57dc`, versionCode 479, preview signer
  `6e48fac4…`, signature and alignment verified, assets checked inside the APK.
- Distribution: the APK is committed at `stage-reports/artifacts/owner-005t/BuildPlan-005T-two-houses-arm64.apk`
  (creating a GitHub release was refused to this session, HTTP 403). CI, mirror, `preview-latest`, `owner-preview-latest`
  untouched. OWNER_VISUAL_NOT_RUN.


## Where the owner's visual failure stands (STAGE BUILDPLAN-ANALYZER-005U-OWNER-VISUAL-FIRST-BAD-FIX-V1)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005U_OWNER_VISUAL_FIRST_BAD_FIX.md`; trace and metrics:
`research/analyzer-005u-owner-visual/`. Branch `analyzer/005u-owner-visual-first-bad-fix-v1` from `074d6ae`. Verdict
`OWNER_VISUAL_FIRST_BAD_FIXED_PARTIAL`. The OWNER judged both 005T houses unrecognizable; that stands until re-reviewed.

- **First bad (fixed):** `openings-v2.ts` set an unread opening's sill at the floor (ASSUMED) and then read it back as
  "reaches the floor", making doors, glazed doors, multi-panel screens and garage doors of unread gaps. Now, without a
  read height, only the plan decides: a drawn swing, or an empty ≤1.3 m gap on the ground storey, is a door; anything else
  is a window placeholder with its kind and heights ASSUMED; never a garage/glazed/multi-panel door from an assumption.
- **Measured:** A01 garage door 1→0, attic doors 5→1; Goździkowce attic doors 6→2 (windows 0→4); no opening lost.
  Controls Rarytasy G2E and Marcówki identical; Cieszynianki changes (assumed doors 6→4, the same correction).
- **Not fixed (named):** A01's attached strips inside the main gable footprint (plan decomposition); Goździkowce's
  integral garage (no garage room on the plan reading). Owner screenshots were not available to this session. No APK.

## A01's false attached bodies (STAGE BUILDPLAN-ANALYZER-005U-N2-PLAN-MASS-FIRST-BAD)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005U_N2_PLAN_MASS_FIRST_BAD.md`; trace: `research/analyzer-005u-n2-mass/`.
Branch `analyzer/005u-n2-plan-mass-first-bad-v1` from `074c956`. Verdict `SAFE_MASS_TOPOLOGY_FIX_WITH_MEASURED_3D_CHANGE`.

- **First bad:** `planBodies` unioned A01's five ground regions (no wall between them) but its rectangularity test
  refused the box because of wall-thin cells: the inner half of the outer wall and a partition core. One house became
  MAIN + two ATTACHED strips with flat roofs inside the gable's footprint.
- **Fix:** inside a group's box, a cell no wider than max(0.5 m, 1.5 × wall thickness) that stands against drawn wall
  (wall + opening ≥ 0.5) is wall material. It never joins regions a wall separates.
- **Measured:** A01 is one body under one gable (model `5ea8bbca…`), exterior openings 20 → 12 (the dropped ones stood on
  interior lines). Rarytasy G2E, Marcówki, Cieszynianki and Goździkowce are byte-identical.
- OWNER_VISUAL_NOT_RETESTED; CI/APK NOT_RUN; `research-isolation` APK-size gate still red from `074d6ae` (known baseline).

## Goździkowce's integral garage (STAGE BUILDPLAN-ANALYZER-005U-N3-INTEGRAL-GARAGE-FIRST-BAD)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005U_N3_INTEGRAL_GARAGE_FIRST_BAD.md`; trace:
`research/analyzer-005u-n3-garage/`. Branch `analyzer/005u-n3-integral-garage-first-bad-v1` from `b19960d`. Verdict
`PARTIAL_ROOM_BOUNDARY_FIX_NO_GARAGE_DOOR`.

- **First bad:** `readInterior` capped a partition at 0.72 × the outer wall (9 px). The garage's fire wall is as thick as
  the outer wall (12 px), so it was never read and the ground floor flooded into one 106.75 m² room.
- **Fix:** a partition may be as thick as the outer wall. It is not treated so within one outer-wall thickness of the
  interior edge (the outer wall's own ink), and solid blocks (chimneys) keep the 0.72 bound.
- **Goździkowce (`5a828478…`):** the garage is its own room, 26.09 m² at x 9.0–13.5 × z 0.3–6.55. Its exterior,
  roof and chimney are byte-identical.
  - It is not labelled: the "8" token was discarded by the page vote.
  - There is still no garage door: the printed `325/225` reads as `176/140`, so the mouth stays an ASSUMED placeholder.
- **Controls:**
  - Rarytasy G2E: identical.
  - Marcówki: one attic T-junction re-trimmed.
  - Cieszynianki: +1 real thick wall and door.
  - A01: +11 real 0.12 m partitions on the ground floor. The outer wall reads 0.152 m, so the old cap was 5 px.
  - Every change was checked against the cached sheet.
- OWNER_VISUAL_NOT_RETESTED; CI/APK NOT_RUN; the `research-isolation` APK-size gate is still red from `074d6ae`.

## Goździkowce's garage door (STAGE BUILDPLAN-ANALYZER-005U-N4-GARAGE-LABEL-CALLOUT-FIRST-BAD)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005U_N4_GARAGE_LABEL_CALLOUT_FIRST_BAD.md`; trace:
`research/analyzer-005u-n4-garage-ocr/`. Branch `analyzer/005u-n4-garage-label-callout-first-bad-v1` from `d5d14be`. Verdict
`SAFE_INTEGRAL_GARAGE_DOOR_RECOVERED`. The garage's identity and the door's kind are source-derived; the door's
dimensions are not.

- **First bad (label):** the page orientation vote (`dedupeOrientations`, merit × glyph count) kept a 3-glyph rotated
  garble `/13` over the upright `8` on the same ink, and `reconstruct-v2` dropped discarded readings before numbering
  rooms.
- **Label fix:** a set-aside reading may number a room only when all of these hold:
  - it is upright;
  - it is the one reading of its ink naming a published room;
  - the same number is printed nowhere else on the storey;
  - the number is still free;
  - the room is within 40 % of the published area.
- **First bad (door):** `GARAGE_DOOR` needed an ATTACHED single-storey body.
- **Door fix:** the one plan `OPEN_SIDE` along a published-garage room's outer face is a vehicle door in any body. Two
  such sides are AMBIGUOUS.
- **Goździkowce (`b022b7c7…`):** `main-room-0-1` is now 8 = Garaż. `opening-0-front-0-2` is a GARAGE_DOOR, 3.22 m from
  the plan gap, kind SOURCE_DERIVED, sill and head ASSUMED (0 / 2.2 m).
- **Callout 325/225:** UNRESOLVED. The template reader saw 3–5 px digits and read 176/140; PP-OCRv6 has no route to ring
  callouts.
- **Controls:** Rarytasy G2E, Marcówki and Cieszynianki are identical. A01 only numbers room 1 = Wiatrołap.
- OWNER_VISUAL_NOT_RETESTED; CI/APK NOT_RUN; the `research-isolation` APK-size gate is still red from `074d6ae`.

## A01's facades, wall first (STAGE BUILDPLAN-ANALYZER-005V-WALL-FIRST-FACADE-ALIGNMENT-V1)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005V_WALL_FIRST_FACADE_ALIGNMENT.md`; ledger and before/after:
`research/analyzer-005v-facade/`. Branch `analyzer/005v-wall-first-facade-alignment-v1` from `eff66f4`. Verdict
`VISUAL_FACADE_FIT_IMPROVED_WITH_EVIDENCE` (not an OWNER pass).

- **Roof axis:** the apex vote counted a render's blue sky as ink, so A01's ridge ran along Z and the front became a
  gable. Ink is now neutral (`topNeutralInkRow`): ridge along X, eave walls front and rear, 2 chimneys.
- **Eaves:** an ASSUMED head above the eaves is lowered under them while ≥ 1.0 m of window remains, else the gap is
  refused by name (knee wall). `OPENING_ABOVE_WALL_TOP`: A01 7 → 0, Goździkowce 1 → 0.
- **Ground front:** the registered face missed the drawn wall by 1–2 px, so the whole wall read as one gap and was
  dropped. Only then is the wall looked for 0.5 m in / 0.15 m out. A01 front: 0 → 4 openings, each within 0.01 u/L of
  the elevation; 2 of 4 kinds right (two tall glazings read as DOOR), heights ASSUMED.
- **Controls:** Goździkowce keeps the N4 garage door, room 8, roof and walls (only a 0.59 m knee-wall gap goes);
  Marcówki, Rarytasy G2E and Cieszynianki identical.
- **Found, not fixed:** `wall-strip.test.ts` has been 40/63 red since 005U-N3 (`d5d14be`); the
  `research-isolation` APK-size gate is still red. OWNER_ZIP_NOT_AVAILABLE; OWNER_VISUAL_NOT_RETESTED; CI/APK NOT_RUN.

## The wall-strip regression, diagnosed (STAGE BUILDPLAN-ANALYZER-005V-N1-WALL-STRIP-REGRESSION-RECOVERY)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005V_N1_WALL_STRIP_REGRESSION_RECOVERY.md`; evidence and the candidate:
`research/analyzer-005v-n1-wall-strip/`. Branch `analyzer/005v-n1-wall-strip-regression-recovery-v1` from `6af3d71`.
Verdict `PARTIAL_REGRESSION_RECOVERY_NOT_ADOPTED`: **no production change**.

- **First bad:** all 40 `wall-strip.test.ts` failures are one assertion (the model wall count). The 005Q fixtures
  register the body at 0.026 m/px against a drawing at 0.05 m/px, so the house's own outer walls (18 px) stand inside
  the interior. 005U-N3 admits partitions up to the outer wall's thickness, so it reads them as partitions.
- **Candidate (not adopted):** a body side with wall ink at < 5 % of its length is unwalled. Its registration is then
  uncertain, and N3's thick partitions are not read on that body. Fixture bodies with this signature score 0.00–0.015;
  real bodies with thick pieces score ≥ 0.35.
  - Result: `wall-strip` 62/63, the 5 real replays byte-identical, N3/N4 unit tests green.
- **Blocker:** `entrance:id` (005N) is correctly registered; its five extra walls are drawn 12 px walls, two of them
  between a garage and the house, like Goździkowce's fire wall. Only a decision on that frozen record can make it
  63/63.
- Committed tree = base: `wall-strip` 23/63; the APK-size gate is still red. CI/APK NOT_RUN; OWNER_VISUAL_NOT_RETESTED.

## The wall guard and the entrance contract (STAGE BUILDPLAN-ANALYZER-005V-N2-WALL-CONTRACT-ADOPTION)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005V_N2_WALL_CONTRACT_ADOPTION.md`; ledger:
`research/analyzer-005v-n2-wall-contract/ledger.json`. Branch `analyzer/005v-n2-wall-contract-adoption-v1` from
`2b3f6ca`. Verdict `ADOPTED_WALL_GUARD_AND_VERSIONED_ENTRANCE_CONTRACT`.

- **Production:** `interior.ts` takes the N1 candidate as is. A body side with wall ink at < 5 % of its length makes
  the registration uncertain (named in `unresolved`), and 005U-N3's thick partitions are not read on that body.
- **Contract:** `FROZEN['entrance:id'].walls` stays 4. A versioned `N3_THICK_INTERIOR_WALLS_EXPECTED` holds 9 for that
  one fixture and redraw only, checked structurally against the five 12 px walls drawn in `entrance()`.
- **Tests:**
  - `wall-strip` 23/63 → 65/65 (all 63 original + 2 new);
  - new `interior-unwalled-side` 5/5 (4 of the 5 red before);
  - N3/N4/005V unit tests and `tsc` green.
- **Replays:** the 5 dev cases are byte-identical to N1. Goździkowce's garage (room 8, fire wall, 3.22 m door) and
  A01's ridge X, 2 chimneys and 4 front openings stay.
- The APK-size gate is still red (KNOWN_BASELINE_FAIL); Rarytasy OWNER m3ea… NOT_RUN; CI/APK NOT_RUN;
  OWNER_VISUAL_NOT_RETESTED.

## A01 front glazing: diagnosed, candidate not adopted (STAGE BUILDPLAN-ANALYZER-005V-N3-A01-FACADE-GLAZING-AND-PROPORTIONS)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005V_N3_A01_FACADE_GLAZING_AND_PROPORTIONS.md`; ledger, candidate patch and
render steps: `research/analyzer-005v-n3-facade/`. Branch `analyzer/005v-n3-a01-facade-glazing-proportions-v1` from
`b353729`. Verdict `PARTIAL_NOT_ADOPTED`: **no production change**.

- **First bad (kind):** `glazingDrawn` counted only ink darker than luma 160, while this plan draws glazing as thin grey
  lines (181–199). Its scan also started at the smaller of the gap's x and y ("mixed min"). So 100/220 and 90/210 were
  doors.
- **First bad (heights):** the FRONT elevation is refused at registration: its silhouette takes in a pergola, and the
  verge overhang along x is unknown. No front opening gets a read height.
- **Candidate (light-line glazing + mixed-min fix + glazed door from glazing and a swing):**
  - A01 front 90/210 becomes glass at 0.89 × 2.10 m.
  - A01 front 100/220 becomes a glass window at the assumed 0.9 m sill — **worse height** (1.30 against 2.20).
  - Control changes verified on each plan: Goździkowce ×3, Marcówki ×1 improved; Cieszynianki ×2 material only.
  - `glazing-symbol` 6/6 (3 red on the base); `wall-strip` 65/65; `tsc` clean.
- Needs a coordinator decision (adopt with the 100/220 caveat, or front elevation registration first). APK-size gate
  still red; CI/APK NOT_RUN; OWNER_VISUAL_NOT_RETESTED.

## A01 front elevation registration: research only (STAGE BUILDPLAN-ANALYZER-005V-N4-A01-FRONT-WALL-REGISTRATION)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005V_N4_A01_FRONT_WALL_REGISTRATION.md`; preregistration, ledger and the
candidate: `research/analyzer-005v-n4-front-wall/`. Branch `analyzer/005v-n4-a01-front-wall-registration-v1` from
`83c4142`. Verdict `PARTIAL_FRONT_REGISTRATION_RESEARCH_ONLY`: **no production change**.

- **Registration works:** scaled on the walls' neutral band (FRONT 411–1027 px; the rear band is also 617 px) by the
  plan's 10.5 m, with the ridge datum as anchor.
  - Ground at −0.26 against terrain −0.72 (error 0.46; −0.32 on the section: 0.06).
  - The four front gaps land on the elevation's openings with u/L residuals ≤ 0.004, in order, not mirrored.
- **Not adopted:** the shared opening-height reader (mean-luma contrast) misses glass drawn with blinds and reflections.
  It reads 100/220 as 0.06–0.99 m and finds nothing on the other three, so adoption would worsen A01.
  - The candidate also adds 2 A01 rooflights and changes one Cieszynianki window and its roof (unverified).
- The N3 glazing patch is not applied. APK-size gate still red; CI/APK NOT_RUN; OWNER_VISUAL_NOT_RETESTED.

## Elevation opening heights: no safe fix (STAGE BUILDPLAN-ANALYZER-005V-N5-ELEVATION-OPENING-HEIGHT)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005V_N5_ELEVATION_OPENING_HEIGHT.md`; trace:
`research/analyzer-005v-n5-opening-height/`. Branch `analyzer/005v-n5-elevation-opening-height-v1` from `631b248`.
Verdict `NO_SAFE_OPENING_HEIGHT_FIX`: **no production change**.

- **First bad:** `verticalOpeningExtent` compares the median grey of each row against wall strips and splits with Otsu.
  On A01's front render, blinds and reflections break the run, and two reference strips land off the wall.
- **Five variants tried** (grey/RGB × Otsu/wall-spread limit, plus a frame-line head). The best reads 1 of 4 openings
  correctly (100/220 at 0–2.11 m), 1 partially, 1 unreadably, and one harmfully: a false 1.3–1.9 m band on 90/210.
  The frame line gives a consistent head (2.11 m on 4/4) but no sill.
- The N4 and N3 patches were not applied; model hashes equal the base.
- VISUAL_NOT_VERIFIED; OWNER_VISUAL_NOT_RETESTED; APK-size gate still red; CI/APK NOT_RUN.

## Elevation openings read as objects (STAGE BUILDPLAN-ANALYZER-005W-GOAL-DRIVEN-VISUAL-ITERATION)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005W_GOAL_DRIVEN_VISUAL_ITERATION.md`; ledger:
`research/analyzer-005w-visual-iteration/ledger.json`. Branch `analyzer/005w-goal-driven-visual-iteration-v1` from
`d2a6cb3`. Status `VISUAL_CANDIDATE_IMPROVED_OWNER_REVIEW_PENDING` (not owner-accepted).

- **New opening reader** in `openings-v2.ts`: an opening's vertical extent is read as an object against the wall. It
  takes the wall's per-row colour from the plan's solid stretches, requires a lintel and stays under the wall top. It
  is used only without a printed height, and only where the contrast reader read nothing or read part of the same
  opening.
- **N4 wall-band registration** feeds openings only, and is accepted per wall only where ≥ 2/3 of the gaps read on it.
- **N3 light glazing symbol** is used only for gaps with read heights.
- **A01 front:**
  - 250/220 → glazing 0–2.09
  - 100/220 → full-height glass
  - 105/210 → entrance door
  - 90/210 → full-height glass
- **A01 rear:** the terrace door now reaches the floor.
- **Controls:** Gozdzikowce, Rarytasy G2E and Cieszynianki are byte-identical. Marcówki has one side opening
  (timber door → glass).
- **Tests:** reconstruction 803/803; tsc clean. The APK-size gate is still red; CI/APK NOT_RUN.
- **Renders** are outside the repo (`/home/user/work005w/005w-renders.zip`).

## A01 attic gables and rooflights (STAGE BUILDPLAN-ANALYZER-005W-N1-A01-ATTIC-ROOFLIGHTS-VISUAL)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005W_N1_A01_ATTIC_ROOFLIGHTS_VISUAL.md`; ledger:
`research/analyzer-005w-n1-attic/ledger.json`. Branch `analyzer/005w-n1-a01-attic-rooflights-visual-v1` from
`224e429`. Status `PARTIAL_ATTIC_RECOVERY` (not owner-accepted).

- **Same-sheet storey plan frame:** a storey whose outer faces span the base plan's pixels on both axes (≤ 1 %) takes
  the base frame moved onto them. The A01 attic plan was on an 8 %-agreement wall-pair fit at 0.923 scale.
- **Side views placed by the openings:** both unlabelled side views are scored against the plan's side-wall gaps and
  swapped together only when each prefers it. A refused side view is registered on the same sheet as its mate (gable
  outline widths). For openings, side views are read at the front/rear sheet scale, with the ridge row on the gable
  apex from the outline.
- **Weak printed heights** (< 0.3 confidence, > 0.5 m off the elevation, no fitting candidate) no longer stand over
  the elevation. A gap nothing read follows its printed same-width sibling, marked ASSUMED_FOR_RENDERING.
- **Chimney cores:** a block a partition runs into keeps its ≥ 0.3 m core (chimneys only).
- **Rooflights** may come from a band view that passed the per-wall opening check.
- **A01 attic:** 4/4 gable windows tall and on the right walls: east `100/220` ×2 newly built, west #2 0–2.20.
  - Rooflights: 2 of 7.
  - Chimneys: 3, which matches front and rear; this is a deliberate change of the brief's "2 chimneys", pending the
    owner.
  - Front unchanged.
- **Controls:** Gozdzikowce, Marcówki, Cieszynianki and Rarytasy G2E are byte-identical; Rarytasy OWNER is NOT_RUN.
- **Wall tone:** it is now grey render (`readMassTones` unchanged). It reads the source's grey ground storey from the
  correctly placed east view; owner to judge.
- **Tests:** reconstruction 817/817; tsc clean.
- **Renders** are outside the repo (`/home/user/work005w-n1/005w-n1-renders.zip`, SHA-256 `0ed20537…`). The APK-size
  gate is still red; CI/APK NOT_RUN.

## Universal openings + one picture (STAGE BUILDPLAN-ANALYZER-005X-REV1)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005X_REV1_GENERIC_OPENINGS_MULTISOURCE_SINGLE_IMAGE.md`; ledger:
`research/analyzer-005x-generic-openings/ledger.json`. Branch `analyzer/005x-generic-openings-multisource-single-image-v1`
from `e9b9e3e`. Phase A `PARTIAL_GENERIC_OPENINGS_ADOPTED`, phase B `ENGINE_ONLY` (not owner-accepted).

- **Plan-first rooflights.** `readTintedCallouts` (source-metrics) reads faint callout rings on tinted knee-wall
  strips. `readPlanRooflights` places each coherent rooflight callout inside the roofed storey on its slope. Renders
  only corroborate.
- **A01 rooflights:** 2 → 6 of 7, matching the plan and the elevations. The missing one is under the watermark. The
  rest of A01 is unchanged.
- **Controls:** Gozdzikowce, Marcówki, Cieszynianki and Rarytasy G2E are byte-identical; Rarytasy OWNER is NOT_RUN.
- **One picture** (`single-image.ts`): deterministic CV turns a perspective picture into the same `BuildingV2`.
  - Eave segments as bodies, gables, `OpeningV2` on the front, rooflights.
  - Emitted as `MODEL ORIENTACYJNY Z 1 ZDJĘCIA`; every value is assumed or visual.
  - Owner's picture: 3 bodies, 3 correct openings + 1 false, 2 rooflights.
  - A second (publisher) picture: poor.
  - No app entry yet (ENGINE_ONLY).
- **Tests:** packages 1194/1195 (APK gate), new 7/7; tsc clean. CI/APK NOT_RUN.
- **Renders** are outside the repo (`/home/user/work005x/005x-renders.zip`).

## One photo: roof types, gables, gates (STAGE BUILDPLAN-ANALYZER-005X-N1)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005X_N1_UNIVERSAL_PHOTO_ROOF_OPENINGS.md`; ledger:
`research/analyzer-005x-n1-photo/ledger.json`. Branch `analyzer/005x-n1-universal-photo-roof-openings-v1` from
`7626403`. Verdicts: GENERAL_OPENINGS_PRESERVED, PHOTO_VISUAL_IMPROVED (two development pictures; hold-out 0/4),
APP_READY for BuildWorld web (ENGINE_ONLY for Android), OWNER_VISUAL_PENDING.

- **Plane roofs** (`v2/plane-roof.ts`): a body's roof as its own planes, each ridge end a gable or a hip. Emitted
  through `createRoofPlane`/`connectRoofPlanes`; walls follow the planes. The drawing path does not use it yet.
- **One picture:**
  - Roof ends are read: plateau, ramp, gable face, party, symmetry.
  - Cross gables are read and become a shallow body with valleys into the main slope.
  - Openings are found by texture: light gates, dark glass, the gable window above the eaves. A door-height prior
    sets the scale.
  - Rooflights are read over the whole roof.
  - The structure no longer depends on the JPEG decoder.
- **Owner photo:** hipped body and bay, cross gable, gate, entrance, arched window, 2 windows, 3/3 rooflights, 0 false
  openings.
- **A01 visualisation:** the eave is now at the gutter (005X had it at the white band), 4 openings, 3 rooflights.
- **Hold-out** (4 other houses): no usable model, refused by name.
- **`readTintedCallouts`** now runs only where a render shows a rooflight: 3 of the 5 controls skip it, and all five
  stay byte-identical. It is still too slow for a phone.
- **BuildWorld** has a "Photo…" entry: the picture is decoded in the browser and opens in the rotatable viewer.

## One photo without a light band; rooflights from the plan first (STAGE BUILDPLAN-ANALYZER-005X-N2)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005X_N2_PHOTO_GENERALIZATION_PLAN_FIRST.md`; ledger:
`research/analyzer-005x-n2-photo-generalization/ledger.json`. Branch `analyzer/005x-n2-photo-generalization-plan-first-v1`
from `28cc5ee`. Verdicts: PHOTO_GENERALIZATION_PARTIAL_DEV_ONLY, PLAN_FIRST_ROOFLIGHTS_FIXED (Android performance
NOT_READY), WEB_APP_PHOTO_ENTRY_UPDATED, ANDROID_ENGINE_ONLY, OWNER_VISUAL_PENDING.

- **One picture, in modes:** the N1 light-band reading first (unchanged, byte-identical on its pictures); then GENERAL:
  the covering grown by its own local colour (picture-wide and per-column hypotheses), eaves kept only over wall, any
  wall colour. Every reading states `mode` and `quality` (DETAILS_SUPPORTED with openings, COARSE_INDICATIVE without).
  A picture without sky over the house is refused before any mode.
- **Development pictures:** Goździkowce, Cieszynianki and Rarytasy G2E now give a closed indicative body (were refused);
  Marcówki (gable facing the camera) is still refused. Gates and doors on multi-finish fronts are often missed; a
  publisher's watermark gives a false rooflight on two of them.
- **Blind photos** (4 Commons photos, frozen before tuning): 0/4 correct. The outline mode (SILHOUETTE) built two wrong
  bodies from trees and mountains, so it is off by default (`outlineFallback`); final code refuses all four by name.
- **Plan first:** the attic plan's rooflight callouts are read whether or not a render shows a rooflight; test with
  plan-only callouts. The ring search has a pooled prefilter that cannot drop a ring (identical readings on four real
  plans), but OCR dominates: still 25-42 s per house on a desktop.
- **Controls:** A01 1661d4bf, Goździkowce 911456a8, Marcówki cf797743, Cieszynianki e4e56292, Rarytasy G2E 9f5fd342 —
  unchanged; Rarytasy OWNER NOT_RUN.
- **NON_MANIFOLD** (owner model): the bay's front wall with its window cut, under a pyramid roof; not fixed.

## A new publisher, WebP, and an exact rooflight OCR gate (STAGE BUILDPLAN-ANALYZER-005X-N3)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005X_N3_CROSS_PROVIDER_SIMPLE_HOUSE.md`; ledger:
`research/analyzer-005x-n3-cross-provider/ledger.json`. Branch `analyzer/005x-n3-cross-provider-simple-house-v1` from the
candidate `629a11d`. Verdicts: OCR_BAR_GATE_EXACT_ADOPTED (Android NOT_READY), NEW_PROVIDER_FAIL_NAMED,
SEGMENTATION_NOT_ADOPTED_RESEARCH_ONLY, OWNER_VISUAL_PENDING.

- **WebP:** `decodeImage` decodes WebP through libwebp (`@jsquash/webp`, WASM, synchronous in Node), bit-exact with libwebp.
  A plan served only as WebP was reported as a page "without a plan".
- **TeA AR-18 TREND P** (new publisher, test only): URL route now reads the plan but refuses on scale (dimension digits 7-9 px,
  below legibility; gates untouched). `Photo…` refuses both renders (clouds and trees are not sky). No model, no false model.
- **Rooflight callouts:** `readTintedCallouts({ requireBar })` returns exactly the full reader's barred readings and skips the
  OCR of barless rings that cannot claim a barred one (directly or through a chain). OCR 536 -> 148 on five plans; whole
  analysis 156-159 s -> 96 s for the five controls; all five models byte-identical; A01 6/7.
- **Segmentation:** licence audit; the only cleared model with roof/sky/vegetation classes (DETR-R50 panoptic ONNX) gives
  scrambled masks in its available export and costs 8.5-11.6 s and 1.1-1.4 GB on a desktop. Not adopted.
- **BLIND-N3** (4 Commons photos, frozen): 0/4 correct, 1 false model (default GENERAL mode).

## Five ARCHON houses, rendered for the owner: eaves, a hipped roof and liveness (STAGE BUILDPLAN-ANALYZER-005Y)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_ARCHON_FIVE_HOUSE_VISUAL_CLOSURE.md`. Ledger:
`research/analyzer-005y-archon-visual/ledger.json`. Branch `analyzer/005y-archon-five-house-visual-closure-v1`, from
`a6dc724`. Verdict: **OWNER_VISUAL_PENDING**.

**Runs**
- All five houses ran the full production path offline, with the ORT recogniser: sealed package → observations →
  metrics → v2 → model → scene → verify.
- On the base commit this reproduces the 005X-N3 models byte for byte.
- On the final head, the full run and the solver replay give the same model for every house.

**Changes**
- **Eaves:** `readEavesOverhang` reads the eaves projection from the section, and it becomes the main roof's
  `overhang`.
  - A01: 0.91 m, corroborated by the printed +3.60.
  - Goździkowce: 0.90 m.
  - Cieszynianki: 0.90 m.
  - Marcówki and Rarytasy: none, as drawn.
- **Hipped main roof (v2):** Cieszynianki's page states a four-way roof. It is now built as a plane roof with an
  eaves projection, and the top-storey partitions follow its planes.
- **Render registration:** an extra span candidate that includes the section's eaves, accepted only at a ground
  error of 0.3 m or less. It was not taken on any final house.

**Models (before → after)**
- A01: 1661d4bf → 40ccaaae.
- Goździkowce: 911456a8 → 1856a617.
- Cieszynianki: e4e56292 → 9478c6d1.
- Marcówki and Rarytasy DEV: unchanged.
- Rarytasy OWNER m3ea: run for the first time from the 005R corpus cache, as a separate, unverified row (b7501212).

**Liveness**
- New ticks inside the tinted-callout search, the roof details and scene compile/verify.
- Longest silence on the desktop: 4.4–7.9 s before, 1.5–2.6 s after.
- Tests: a 12-minute healthy run, a 50 s silence and a cancel (TS), and a 12-minute heavy step (Kotlin).
- No time limit was added.
- Android: ANDROID_LIVENESS_NOT_DEVICE_VERIFIED.

**Named gaps**
- A01 depth is 8.008 m against the printed 830: the rear wall strip is read as a zone.
- A01 is missing its 7th rooflight: the ring is undetected.
- Goździkowce: 0/7 rooflights and no callouts read, because the template OCR misreads them.
- Cieszynianki: no garage door, no chimneys, no porches.
- Marcówki: the balcony door has a timber leaf.

**Research**
- Paddle on callout halves: 104/142 exact against the template's 63/142, and 71/71 confident readings correct.
- Recommended as the next step, gated by the plan's gap width.

## Source to feature: why the analyzer lost what a person sees (STAGE BUILDPLAN-ANALYZER-005Y-N1)

Report: `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_N1_SOURCE_TO_FEATURE_DEBUG.md`.
Ledger: `research/analyzer-005y-n1-source-to-feature/ledger.json`.
Branch `analyzer/005y-n1-source-to-feature-debug-v1`, from 005Y `98df11f`. Verdict OWNER_VISUAL_PENDING. Not ALL_GREEN: the tracked-APK > 32 MB gate stays a known failure.

What changed:
- **Plan callout rings are read by the pinned recogniser in the metric phase** (`callout-recogniser.ts`, schema 1.9.0 `calloutRings`).
  - Gate: both halves stable and confident (posterior and mean ≥ 0.9), the model's own answer, 2–3 digits, no unread glyph (refuses 118→18, 105→5), an opening's size.
  - A half refused only by the bracket is taken when a sibling ring on the sheet reads the same pair outright.
  - Tinted-only rings feed roof windows, not opening callouts.
  - Without a recogniser the set is byte-identical.
- **A section with no ladder is registered for chimneys only, by two anchors**: the slab span against the plan, read through watermark gaps, and two printed levels.
  - A single-storey chimney stands where the section draws a stack above its drawn roof line.
  - A chimney no longer forces a hipped roof back to a gable: its penetration is cut plumb in its plane.
- `verify.ts` no longer moves an assumed sill alone under a printed height.
- `FEATURE_DEBUG` trace (`featureTrace`): write-only, hashes unchanged.

Five full offline production runs with PaddleOCR (model before → after):

| house | before | after | change |
|---|---|---|---|
| a01 | 40ccaaae | be796f9f | printed opening sizes |
| gozd | 1856a617 | 68d6f2e7 | rooflights 0 → 7, printed opening sizes |
| marcowki | cf797743 | bf80f455 | geometry unchanged |
| ciesz | 9478c6d1 | f512a136 | chimneys 0 → 2, hip kept |
| rary | 9f5fd342 | 3f0f7183 | east heads 2.9 → 2.3, front sizes |

Longest heartbeat silence ≤ 2.6 s; runs 20–35 % longer.

Still open, each with its first bad step in the report:

| house | open item | first bad step |
|---|---|---|
| gozd | 7 ground callouts | precision gate |
| gozd | ridge +8.36 and elevations | section text |
| a01 | 7th rooflight | ring on a bed drawing |
| a01 | depth 8.30 | layout |
| ciesz | garage door | garage wall line |
| ciesz | porches | layout |
| ciesz | elevation silhouettes | roof missing from the silhouette |
| marcowki | entrance read as a window | family cascade, weak swing test |
| rary | rear 230/230 | gate |
| rary | phantom 471/71 | ring detector |
| OWNER m3ea | not touched | — |

## Shared primitives across houses: corners, frames, chimney hosts, weak heights (STAGE BUILDPLAN-ANALYZER-005Y-N3)

Status: **PARTIAL_SOURCE_GROUNDED · OWNER_VISUAL_PENDING**. Branch `analyzer/005y-n3-cross-house-architectural-primitives-v1`
from `e1806e0`; report `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_N3_CROSS_HOUSE_ARCHITECTURAL_PRIMITIVES.md`, ledger
`research/analyzer-005y-n3-architectural-primitives/ledger.json`. Each rule was checked on another house or an ARCHON
analog (Trytomy, Arganie, Sasanki 3; Melisa 2 refused by the plan reader) before it was taken.

| Primitive | Where | Effect on the five houses |
|---|---|---|
| A wall behind a gable frame reaches the roof plate (strip boundary read inside the wall) | `geometry/compile.ts`, `wall-compiler.ts` | Marcówki: the triangle under both eaves gone; no other mesh changes |
| Door convention needs no glazing by either symbol | `openings-v2.ts` | Goździkowce corner-window piece, Cieszynianki 2 × 90/150: DOOR → WINDOW |
| Corner assembly (`cornerAssemblies`, `ALIGNS_WITH` CORNER_GLAZING) | `openings-v2.ts`, `emit.ts` | A01, Goździkowce, Cieszynianki; geometry unchanged (corner square stays wall) |
| Chimney against the roof covering its block (`hostRoofTopAt`) + plumb cut in attached planes | `roof-details.ts`, `emit.ts` | Rarytasy DEV chimneys 1 → 2; A01 chimney/wall overlap stated |
| Storey common head over a weak printed height (`commonHeadReading`) | `openings-v2.ts` | Rarytasy rear glazing 230/290 → 230/230 (as printed) |
| Silhouette views off the printed terrain not read for opening heights (`viewGroundRefusals`) | `openings-v2.ts` | Rarytasy garage window sill 1.48 → 0.80 m |

Model hashes (first 16): A01 `2ebcf05b9bdb3120` → `d67a026f8cf93dff`, Goździkowce `869774d095b76fcb` → `b0eb6d82ae56b327`,
Marcówki `124e5abc5e6959d8` (unchanged; scene changed), Cieszynianki `2ac1ed37c1af60c0` → `4de216ed46550423`, Rarytasy DEV
`3f0f71833f035914` → `f6886fd278755ee5`. Rooflights (A01 6, Goździkowce 7), chimneys (A01 3, Cieszynianki 2) and roof kinds
unchanged; NON_MANIFOLD 0; no new GAP/INTERSECTION; A01 INTERSECTION 2 → 0. Max heartbeat gap 2.93 s.

Unresolved, named: Marcówki stair (landing 0.30 m into the east wall; partitions under the flight at full height — all 7
INTERSECTIONs; needs a stair-soffit top profile or the stair layout in reconstruction); Rarytasy entrance door opening
outward still a window; side-view registration itself; phantom 421/71; chimneys lost for want of a registered side view
(Arganie, Trytomy); corner posts kept by the model invariant; OWNER m3ea NOT_RUN.

## Source-grounded architectural reasoning: stairs in their shaft, doors under callouts, rooflight symbols, AI second look (STAGE BUILDPLAN-ANALYZER-005Y-N4)

Status: **PARTIAL_SOURCE_GROUNDED · OWNER_VISUAL_PENDING**. Branch `analyzer/005y-n4-general-architectural-understanding-v1`
from `02cda69`; report `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_N4_ARCHITECTURAL_UNDERSTANDING.md`, ledger
`research/analyzer-005y-n4/ledger.json`. No new analog acquired; Trytomy, Arganie and Sasanki 3 replayed as controls.

| Rule | Where | Effect on the five houses |
|---|---|---|
| A landing climbed onto over its edge riser starts on that riser (`LANDING.onRiser`, opt-in; default unchanged) | `model/stair-layout.ts`, `schema.ts`, `reconstruction/v2/emit.ts` | Marcówki U stair 3.89 → 3.62 m deep (one going too far before) |
| A stair against the walls beside its flights, moved ≤ 0.15 m with its slab hole; walls walked into are under it; opposite walls too close → refused, ≤ 3 cm split and named | `reconstruction/v2/stair-fit.ts` | Marcówki moved (−0.037, +0.082) m |
| Interior partitions under a flight stop at its stepped underside (POLYLINE top); nothing deleted | `reconstruction/v2/stair-fit.ts` | Marcówki 4 partitions (room 5, `**` closet); INTERSECTION 7 → 1 (named 2 cm chimney/wall residual) |
| A door symbol under a printed callout: hidden samples neither ink nor paper; the leaf gives swing and hinge (`doorLeafFound`, `OpeningV2.leaf`) | `reconstruction/v2/openings-v2.ts`, `emit.ts` | Rarytasy entrance WINDOW → door opening OUT, hinge at the drawn jamb; Marcówki entrance hinge from the drawing |
| Rooflight drawn symbol read only when it clearly wins (`drawnRooflightSymbol`) | `reconstruction/v2/roof-details.ts` | none passes on the five houses: positions stay at the ring, uncertainty named; A01 6/7, Goździkowce 7/7 |
| AI_SECOND_LOOK: one flagged ambiguity, crop + hashes + 2–3 reader hypotheses, record `AI_SAYS/CV_SAYS`, provenance AI_SUGGESTED, owner consent required | `source-vision/second-look.ts` | no key, no consent: all three real questions `AI_SECOND_LOOK_LIVE_NOT_RUN`; production stays DETERMINISTIC_ONLY |

Not done, named: pierless corner glazing (Goździkowce: grey-ring OCR 260/140 → 700/40 and 110/140 → 416/147, gap extent
over a lighter-hatched wall, and the `OPENING_TOUCHES_WALL_EDGE` contract — design only); winders (`winderRegions` stays
empty; the analogs with winders fail earlier in `findTreadLadders`, so the ≥ 3 analog stairs gate is NOT met); Rarytasy
garage extent and phantom 471/71, sidelight, canopy and post; A01 7th rooflight ring; OWNER m3ea NOT_RUN.

## The first valid 3D preview: the last valid model when a later object is refused (STAGE BUILDPLAN-ANALYZER-005Y-N7-P1)

Status: **OWNER_TEST_PENDING**. Branch `claude/new-session-3kzcgh` from `89c88ce`; report
`stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_N7_P1_FIRST_VALID_3D_PREVIEW.md`. The owner's house was refused at
command 21 (`ring-attached-1-0`, `WALLS_OVERLAP` between the ring's own w1 and w3: an attached body read narrower than
its two walls) after a valid main body. Now `candidate.ts` `fitPreviewProgram` cuts the refused object out atomically
with its body and dependants, keeps the base checkpoint (levels, main body floors and walls) and delivers
`PARTIAL_3D_PREVIEW`; a refusal in the base is never cut around (minimal base or refusal, no invented house). The
result carries `preview` (built / missing / the refusal / provisional `HEIGHT_ASSUMED_FOR_PREVIEW`,
`SCALE_NOT_VERIFIED`) and `sourceBasis` (the plan the walls came from, by hash). The phone stores it with the scene and
shows "Model częściowy 3D" / "Otwórz model częściowy 3D" with what was rebuilt, what is missing and why.
Proof: SLIVERTON (synthetic) reproduces the owner's failure signature end to end through the APK's own `analyzer.mjs`;
47/47 stress cases on the 8 real programs; 8/8 corpus models byte-identical. APK 1304
(`e61f50ed…`, analyzer `3d57e65a…`). Not seen on a device (ANDROID_3D_NOT_DEVICE_VERIFIED). P2/P3 not started.


## Facades against the plan: openings read on registered elevations (STAGE BUILDPLAN-ANALYZER-005Y-N7-P2)

Status: **OWNER_TEST_PENDING**. Branch `claude/new-session-3kzcgh` from `4155239`; report
`stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_N7_P2_SOURCE_REGISTERED_FACADE_ALIGNMENT.md`. `viewAudit` says which
elevation is used how (and why not, and what that loses); `scanFacadeOpenings` / `measureOpeningOnView` read openings
on each registered view; `alignFacades` names every plan↔view difference in metres (MISSING/EXTRA_IN_MODEL,
HORIZONTAL_OFFSET, WIDTH/SILL/HEAD_MISMATCH, WRONG_FACADE, UNREGISTERED_VIEW) and corrects only on consistent
evidence. On the 8-house corpus one correction passes: Marcówki garage door head 2.75 → 2.25 m (printed 225 picked by
the ridge-registered front view over an equally scored 275); the other 7 models are byte-identical. Solver 2.4.0.
APK 1305 (`000ef5f4…`, analyzer `0e46961d…`); its bundle on live Marcówki gives model `8541ca10…` = the replay, and on
SLIVERTON the same partial preview as 1304. Goździkowce stays unregistered (no anchors). Not seen on a device. P3 not
started.

## A thin attached body adjudicated on the source before the partial preview (STAGE BUILDPLAN-ANALYZER-005Y-N7-P2R)

Status: **OWNER_TEST_PENDING**. Report `stage-reports/STAGE_BUILDPLAN_ANALYZER_005Y_N7_P2R_ATTACHED_GEOMETRY_BEFORE_PARTIAL.md`.
An attached body narrower than its own two walls (the `WALLS_OVERLAP` w1/w3 refusal at `createWallRing`) is read on
the plan's ink, its printed chains and the registered elevations (`thin-body.ts`): WIDEN, SHARED_WALL,
DRAWN_THIN_WALLS or SOLID_WALL is built when exactly one holds and nothing printed or seen contradicts it; otherwise
the N7-P1 partial preview stands with every reading and FIRST_BAD in `thinBodies`. Proof: Marcówki with its garage
misread as a 0.45 m strip (research-only injection) is refused without P2R and recovered with it to a model
byte-identical to the corpus one (`8541ca10…`); synthetic THINWALL and SLIVERTON_DIMENSIONED complete; SLIVERTON (a
printed dimension contradicting the drawing) stays partial. 8/8 corpus models byte-identical. P2 comparisons now say
CONFIRMED_MATCH / NOT_OBSERVED / CONFLICT / VIEW_NOT_REGISTERED; WRONG_STOREY (never detected) dropped. Solver 2.5.0.
APK 1306 (`b6f8f346…`, analyzer `b67d77fa…`). The owner's private benchmark is not claimed fixed. P3 not started.

## Production pipeline audit by a six-reviewer Council (STAGE BUILDPLAN-ANALYZER-N7-COUNCIL-001)

Status: **AUDIT_DONE, NO CODE CHANGED**. Report `stage-reports/STAGE_BUILDPLAN_ANALYZER_N7_COUNCIL_001_AUDIT.md`,
artifacts and the six reviews in `stage-reports/artifacts/analyzer-n7-council-001/`, harnesses in
`research/analyzer-n7-council/`. Six separate reviewers (A source, B metric/thickness, C plan decomposition,
D emission/repair, E views/verification, F mobile/refutation) audited the path from `runAnalysis` (1332 reachable
functions) to the phone; F then challenged every finding. The owner's signature (`21 createWallRing
ring-attached-*-0 WALLS_OVERLAP`, checkpoint 16) implies a single-level house. Three mechanisms reproduce it:
(1) a thin attached body whose far wall has windows reads as CANOPY_ON_POSTS → KEEP_PARTIAL (F-R1, CONFIRMED
end-to-end; with 4 windows the body vanishes silently); (2) `repairRing` narrowing a ring below 2t after P2R with the
record dropped (D-1, CONFIRMED at function level); (3) a result from an older solver, which the phone cannot rule out
because the stored result drops the analyzer version (F-2). Further confirmed: house-wide T from a median that
includes partitions (B-1), frames sized from the house T (D-3), plan tiles crossing drawn walls and BLOCKING → COMPLETE
(C-1), a set-back garage lost silently (C-2), plan copies never reconciled (A-1), opening heights from views with a
refused ground (E-3). Recommended first fixes (not implemented): thin-body band robust to openings; one wall-thickness
source plus a ≥ 2t ring check where rings are built; plan decomposition bounded by drawn walls. No APK, no P3.

## Evidence-based wall recovery and run provenance on the phone (STAGE BUILDPLAN N7-COUNCIL-FIX-01)

Status: **OWNER_TEST_PENDING**. Report `stage-reports/STAGE_BUILDPLAN_ANALYZER_N7_COUNCIL_FIX_01_WALL_RECOVERY_AND_RUN_PROVENANCE.md`.
Solver 2.6.0. Council F-R1: a thin body's far wall is read along its length — masonry pieces with opening-sized gaps,
each gap explained by the source (glazing drawn across it, or a chain measuring it); posts, a wall that stops and bare
gaps stay unclosed. D-3: frames take the host wall's thickness. E-1: an elevation corroborates a body only by drawing
its outline (far corner, top) in columns no other body occupies; trees, hedges and a body behind are NOT_DECISIVE.
F-2: every result carries `RunProvenance` (run id, time, APK version, LOCAL/SERVICE, solver, SHA-256 of the
`analyzer.mjs` that ran, model and checkpoint hashes, state), kept with the scene, in the local run log and in
`analysis-runs/provenance.json`, shown and copyable; older results read VERSION_UNKNOWN. Each ring refused for its own
walls carries `ringCollisions` (thin-body selection, width/T, far-face ink before/after openings, readings, decision,
whether reconciliation moved it — first-attempt records now kept — and whether P1 removed it). THINWALL with 2×1.5 m
windows: before `21 createWallRing ring-attached-0-0 WALLS_OVERLAP`, after COMPLETE with both windows; with 4 windows
the body lost by the plan decomposition is named (`zoneBodies`), not recovered. 8/8 corpus models byte-identical; P1 on
SLIVERTON unchanged. APK 1307 (`bbaac49d…`, analyzer `6453937c…`). The owner's benchmark is not claimed fixed.

## Image-role classification from pixels (STAGE BUILDPLAN IU-01 IMAGE UNDERSTANDING)

Status: **RESEARCH_PARTIAL — not ready for integration.** Report `stage-reports/STAGE_BUILDPLAN_IU_01_IMAGE_UNDERSTANDING.md`,
code `research/image-understanding/`, numbers `stage-reports/artifacts/iu-01/`. Production analyzer, SourcePackage,
hashes and reconstruction unchanged; no APK. Audit: roles come only from URL slug, caption and channel
(`archonRoleClaims` → `mergeRoleClaims` → `normalizeRoles`); no stage looks at pixels; interiors become
`PERSPECTIVE_RENDER` and reach the exterior camera solver; on the brief's negatives the text path is unsafe in 8/11
(an interior captioned "elewacja" reaches the facade extractors). Council A-1, A-2/A-6 and A-5 reproduced at `d94b1c1`.
1352 ARCHON images labelled from anonymised sheets (agent, not OWNER; 15 publisher mislabels confirmed), split by
project (TRAIN 17 / VAL 10 / TEST 7). Frozen MobileNetV3 + linear head, calibrated on project-grouped out-of-fold
predictions, fused with metadata and a geometric check (C), plus a post-hoc novelty gate (C2): on 210 TEST images of
7 unseen ARCHON houses 0 errors, 2 UNKNOWN, interiors separated from exteriors (production: 0/69). Out of the ARCHON
style it fails: on 177 synthetic images every trained head errs in 44–60 % of accepted cases, often with confidence
≥ 0.8, and 31/54 synthetic perspectives captioned "elevation" are accepted as elevations. On a blind set of 170
Wikimedia Commons images (frozen before the first run) C2 routes no perspective or interior to the facade extractor
but accepts only 46 % and is wrong in 33 % of acceptances (three sections reach the facade route). Recommendation: do not
integrate; IU-02 = building mask, vanishing-point projection check, a second licensed style in the data.

## Geometry-first image understanding and clean facades (STAGE BUILDPLAN IU-02)

Status: **RESEARCH_PARTIAL — gate promising, clean facades not adopted.** Report
`stage-reports/STAGE_BUILDPLAN_IU_02_GEOMETRY_FIRST_AND_CLEAN_FACADES.md`, code `research/image-understanding/iu2/`,
numbers `stage-reports/artifacts/iu-02/`, preregistration frozen at `d15abbe` before any FINAL image existed. Production
analyzer, SourcePackage, solver, reconstruction and Android unchanged; no APK. A projection test (line-family drift with
uncertainty, radial vanishing point, panels) inside a building mask (classical CV for drawings, UperNet ADE20K for
renders) plus an OpenCLIP+geometry classifier routes an image to the facade extractor only when both agree. On 890
FINAL images (LoC HABS/HAER, new synthetic houses, 5 fresh ARCHON families, IU-01 test) it routes 0 perspectives,
interiors, sections or multi-view sheets (IU-01: 161); top-1 on the independent multi-style set 88 % vs 44 %. Elevation
coverage 96/160 = 60 % (CI 52–67 %) misses the 70 % bar (ARCHON renders are often INCONCLUSIVE). The deterministic
clean-facade preprocessor keeps synthetic corners within median 1.2–1.6 px / p95 2.5–3.3 px but loses or invents
openings outside flat drawings, and the unchanged extractor reads less from clean rasters (36 → 21 readings,
15 → 11 registered views on 5 DEV houses). Labels of real images are agent labels, not human-verified. SegFormer-B0
is research-licensed and must not ship.

## Safe image routing and geometry preservation (STAGE BUILDPLAN IU-03A)

Status: **RESEARCH_PARTIAL — nothing integrated.** Report `stage-reports/STAGE_BUILDPLAN_IU_03A_SAFE_ROUTING_AND_GEOMETRY.md`,
code `research/image-understanding/iu3/`, numbers `stage-reports/artifacts/iu-03a/`, preregistered at `f468d04` before
the test set existed (IU-02's 890 FINAL images are development data now). VETO_ONLY keeps the production text route
and lets the pixels only take an image away from the facade extractor (vanishing point, panels, or P(not elevation) ≥
0.60 from the IU-02 head); it never adds a route or rewrites roles. On 6 fresh ARCHON houses run through production
(124 SourcePackage assets) the publisher's roles were all right: LEGACY and VETO_ONLY 24/24 elevations, 0 non-elevations;
STRICT_IU02 6/24. With every test image deliberately captioned "elevation" (ARCHON + 30 new synthetic houses) LEGACY
routes 227/227 non-elevations, VETO_ONLY 1/227 at 74 % of elevations kept, STRICT 0/227 at 56 % — the miss and one
mandatory negative are near-frontal perspectives the unmasked projection test called INCONCLUSIVE. Part B traced why
clean facades break the solver (a white background is "neutral" to the wall-band scan, the ground line disappears,
uniform light glass defeats the dark-glass opening reader) and built `FacadeGeometryEvidence` plus a research adapter
feeding its outline to the unchanged solver as SILHOUETTE: on DEV 40 vs 31 correct readings and 17 vs 15 views, but
on the test houses 12 vs 15 (the outline's top is a chimney, which the solver takes for the ridge). Labels are agent
labels; a 124-row human review sample is ready.

## Lightweight masked perspective veto (STAGE BUILDPLAN IU-03B)

Status: **RESEARCH_PARTIAL.** Report `stage-reports/STAGE_BUILDPLAN_IU_03B_LIGHTWEIGHT_PERSPECTIVE_VETO.md`, code
`research/image-understanding/iu3b/`, numbers `stage-reports/artifacts/iu-03b/`, frozen at `88f80cc` before any control
image existed. Production analyzer, Android, SourcePackage, reconstruction, `views.ts`/`frame.ts` unchanged; no APK.
After the unchanged IU-03A VETO_ONLY, the IU-02 projection test runs again inside a classical OpenCV sky/foliage-free
mask (no weights, 165 MB, 0.15 s/img on a desktop core; phone not measured), only on a trigger. On a new control set
(30 synthetic houses, new negatives, 4 never-seen ARCHON families, agent labels) it cuts near-frontal perspectives
reaching the facade extractor from 5 to 2 (of 189 non-elevations) with no elevation lost (90/120 under adverse captions,
16/16 under real ones). The two left are weak-evidence images that no mask — classical, UperNet or ground truth —
turns into a vanishing point; they are recorded as conflicts, not rerouted. UperNet adds nothing over the classical
mask; no learned segmenter was needed. FacadeGeometryEvidence integration requirements are written down only.

## Wall thickness and ring guard (STAGE BUILDPLAN N7-COUNCIL-FIX-02)

Status: **DONE — APK 1308, solver 2.7.0.** Report `stage-reports/STAGE_BUILDPLAN_N7_COUNCIL_FIX_02.md`, numbers
`stage-reports/artifacts/analyzer-n7-fix02/`. Council B-1/B-2: the exterior wall is read off the bands on each body's
outer faces (`exterior-walls.ts`), not from the median of every band, and the layout gates bodies with the thickness
the emitter builds them with; a body whose own faces agree on another wall is built with it; an estimate says it is
one. Council D-1: the wall reconciliation never narrows a ring below its own two walls (0.62 → 0.57 m is refused and
named). D-2/C-4/B-3: every ring rectangle is checked before emission, and a storey refused over a sound one leaves the
storeys below standing. Eight known houses: 6 byte-identical, A01 (0.427 → 0.447 m) and Goździkowce (0.304 → 0.431 m,
pseudo-partitions from the outer wall's inner layer gone) changed with the source's faces as the reason. Not fixed
here: plan decomposition (Council C-1/C-2, next). The OWNER's private benchmark was not reproduced and is not claimed.

## Garages and attached bodies kept (STAGE BUILDPLAN N7-COUNCIL-FIX-03)

Status: **DONE — APK 1309, solver 2.8.0.** Report `stage-reports/STAGE_BUILDPLAN_N7_COUNCIL_FIX_03.md`, numbers
`stage-reports/artifacts/analyzer-n7-fix03/`. Council C-1/C-2, fixed where the body was lost: a wall crossing a grid
line is read at the faces the grid thinned into it, a corner pier's ink included (set-back garage); a built rectangle
never crosses a facade seam (`facadeSeams`); a body the storeys above stop short of on a wall is cut into the house and
a one-storey body (`splitAtUpperSeams`); a pocket walled on three sides behind jambs, a car deep, with a printed gate
width, a leaf or a door into the house, is a garage behind its gate (`shutGateBays`), a porch, carport or blank hole
stays open and named. Every walled area of the base plan is weighed against the model's bodies (`bodyCompleteness`):
a drawn body nothing stands on makes the run `PARTIAL_3D_PREVIEW` / `BODY_MISSING_FROM_MODEL`, the built model kept and
the phone naming it. Eight known houses: models byte-identical. Open: a face set back less than `minCellM` (0.45 m) is
built to the house's line (C-3); the silhouette gate's BLOCKING still reads COMPLETE. The OWNER's private benchmark
was not reproduced and is not claimed.

## Set-back precision and honest completeness (STAGE BUILDPLAN N7-FIX-04)

Status: **DONE — APK 1310, solver 2.9.0.** Report `stage-reports/STAGE_BUILDPLAN_N7_FIX_04.md`, numbers
`stage-reports/artifacts/analyzer-n7-fix04/`. A garage set back 0.15–0.60 m is built to its own face (6.00 m within
0.03 m) with the house at 10.20 m: the faces the grid thins are kept beside their line (`thinnedPx`, `recoverFaces`,
inward only), the dimension ladder takes the nearest tick and a landed overall dimension, and a gate pocket reached
into the strip before it is cut to its walled part. A chosen layout holding an unresolved BLOCKING reason makes the
preview `PARTIAL_3D_PREVIEW` / `LAYOUT_BLOCKING_UNRESOLVED`, the model kept. `modelCompleteness` separates the
accepted decomposition's coverage, unresolved areas, walls the plan draws that nothing accounts for, conflicts and
model refusals into COMPLETE / COMPLETE_WITH_OPEN_QUESTIONS / PARTIAL. Eight known houses: models byte-identical
(1 COMPLETE, 7 with open questions; Marcówki's 1.0 m wall before the garage named). Open: the silhouette check's
step sample cannot tell unstated eaves from a misplaced step. The OWNER's private benchmark was not reproduced and is
not claimed.

## Completeness on every result, unexplained length apart from its band (STAGE BUILDPLAN N7-PATCH-04A)

Status: **DONE — APK 1311, solver 2.9.0.** Report `stage-reports/STAGE_BUILDPLAN_N7_PATCH_04A.md`. The phone shows
"Kompletność modelu" for every result and stored record that carries `preview.completeness` (`hasDetails`), on the
result screen and the source sheet alike, headed by the verdict (`COMPLETE_WITH_OPEN_QUESTIONS`: "Model zbudowany, z
otwartymi pytaniami"; partial only when the record is partial). An unexplained wall carries `bandLengthM`,
`unexplainedLengthM` and its `fragments`; Marcówki: 1.79 m unexplained of a 9.45 m band (was reported 9.45 m). Eight
known houses: models byte-identical. Open: the band before Marcówki's garage runs on over a planter (≈ 1.37 m of the
1.79 m), band extraction untouched.

## Sasanki 3: dach krzyżowy i górne ściany (STAGE BUILDPLAN N8-01 / FIX-05A)

Status: **DONE — solver 2.10.0, bez APK (odniesienie 1311).** Report
`stage-reports/STAGE_BUILDPLAN_N8_01_SASANKI_ROOF_AND_UPPER_WALLS.md`, numbers `stage-reports/artifacts/analyzer-n8-01/`.
FIRST_BAD on the plan: the flood shut cells on drawn lines, so the paving before a garage set back 0.70 m and a canopy
outline behind it 0.80 m were built, the wing went into one 11.60 × 10.45 m rectangle under one gable along X, and the
attic's front and rear walls became eaves walls 0.099 m tall (4 × `OPENING_ABOVE_WALL_TOP`). Fixed generally: a strip
narrower than a body that only line work shuts, in front of a wall and running out to the open, with little wall or ink
in it, is ground (`lineWorkStrips`); a facade face at a corner block is weighed against the plan's wall band; the ridge
vote and a wing's top skip the main span's end a wing stands against; a wing reaching the main ridge over an attic
storey carries its own gable (ridge from the section datum, eaves from the stated pitch) run into the main slope along
two valleys; its plan rooflights are cut in its own planes. Sasanki: two bodies, main ridge along Z with front and rear
gables, the wing's ridge along X, garage door and rear door read, 4 openings cut, BuildWorld "geometry ok"; footprint
115.45 m² (ARCHON 116.22). Eight houses: 6 byte-identical, Rarytasy geometry-identical (evidence text only). Worse/open:
the block read as a chimney is no longer read, the party wall is two exterior walls (attached-body convention), a
0.54 m pass in it, 2 of 3 left rooflights. Trytomach (attic registered at the ground's scale) and Arganiach (attic scale
from 2 anchors, no regions) have another cause; not fixed.

## Trytomach i Arganiach: skala i rejestracja poddasza (STAGE BUILDPLAN N8-02A / FIX-05B)

Status: **DONE — solver 2.11.0, bez APK.** Report `stage-reports/STAGE_BUILDPLAN_N8_02A_ATTIC_SCALE_REGISTRATION.md`,
numbers `stage-reports/artifacts/analyzer-n8-02a/`. Correction of N8-01: Trytomach's attic sheet is at the ground's
scale (0.0213 m/px; the 0.0297 chain registration pairs right values with wrong pixel spans); its FIRST_BAD was the plan
extent cut to the chained detail. Arganiach: attic scale 0.0090 from 2 anchors (room 7 "474" spans ≈ 172 px, 0.0275),
then a wall-pair fit at 0.684 laying the attic on inner walls. Fixed generally: a plan's extent keeps walls joined to the
chained ones at corners, tees or as end walls broken by openings, not an eaves outline and not a band let in by axis only
(`wallsJoinedTo`); an upper plan whose outer-wall frame lies on a body's faces below beats a fit onto inner walls unless
that fit shares twice the wall, and ties are weighed only among such placements. Trytomach: attic on the full
12.99 × 7.25 m, gables closed; Arganiach: attic on the 14.20 × 8.62 m main body, garage one storey; both "geometry ok",
coverage conflicts gone. Eight houses: 6 byte-identical (Sasanki c007ce8b). Open: Arganiach's void over the living room
not cut in the attic slab, attic rooms merged in both, Arganiach's garage door still a window band, its flat garage roof
height assumed (3.57 → 2.80 m).


## Jedna wspólna ściana domu i garażu (STAGE BUILDPLAN N8-02B / FIX-05C)

Status: **DONE — solver 2.12.0, bez APK.** Report `stage-reports/STAGE_BUILDPLAN_N8_02B_SHARED_PARTY_WALL.md`,
numbers `stage-reports/artifacts/analyzer-n8-02b/`. FIRST_BAD: the emitter built a ring per body, so the one band a plan
draws between a house and a garage became two exterior walls (Sasanki 2 × 0.43 m for a 0.23 m band, Marcówki 2 × 0.49
for 0.42, Rarytasy 2 × 0.441 for 0.275); the doorways on that face were read on the house wall's centre line at its
thickness, and the watermark over the band opened two false passes in Sasanki (0.54 and 0.72 m). Fixed generally
(`v2/party-wall.ts`): every contact between two bodies is read across on the plan — one consistent band thinner than
both walls is one wall of the drawn thickness on the band, built once by the body on whose side it lies; two bands, or a
band as thick as both walls, stay two walls; too little or inconsistent ink, or a corner that cannot be closed, stays
two walls with the conflict named. Bodies sharing a wall are built wall by wall (`body-envelope` tag, read as envelope by
BuildWorld and the mobile bundle); interiors, slabs and the flat roof reach the band; the shared wall's doorways are read
on the band. Sasanki's stair partition: the 2.9.0 "2.48 m wall with a 1.11 m door" was a misreading (the winder's skew
edge); the drawn 1.31 m piece is back with the real door to the store under the stair (a door at a partition's end only
where its swing is drawn); the garage's 9 → 8 door kept (a block at the wall face is no jamb). Eight houses: 5
byte-identical (Trytomach and Arganiach attics unchanged; Arganiach's contact UNDECIDED, named — no band drawn), Sasanki,
Marcówki and Rarytasy changed by the rule; all 8 validate and compile with no diagnostics, every opening physically cut.
Open: Sasanki's attic door into room 8 is read but not cut (under the main roof's slope the shared wall stands 1.64 m;
the roofs are not cut to each other), the winder's skew edge, 4 cm inner-face step in Marcówki, Arganiach's body split.

## Arganiach: topologia garażu i brama (STAGE BUILDPLAN N8-03A / FIX-06A)

Status: **DONE — solver 2.13.0, bez APK.** Report `stage-reports/STAGE_BUILDPLAN_N8_03A_ARGANIACH_GARAGE_TOPOLOGY.md`,
numbers `stage-reports/artifacts/analyzer-n8-03a/`. FIRST_BAD: the plan draws no wall where the garage (`attached-0`)
meets the house (`main`) — the garage room runs on under the upper storey to z≈6.45 — but N8-02B read the contact as
UNDECIDED (0 of 215 positions inked: "too little") and both bodies built a full exterior wall across the garage; the
garage room was cut in two, its label withheld (16.38 of 35.06 m²), so the gate and the west door lost their garage, and
the front elevation's gate heights went to the non-existent contact wall as a 5.92 m "door". Independently, the overhead
door's east track ran on into the red "595" dimension (3.66 vs 3.01 m), so the tracks were refused and the gate became a
4.98 × 1.30 window. Fixed generally: a contact with no wall ink and its walls across drawn at both ends is OPEN (no wall
on either body, rooms either side joined, the gaps on it omitted with the reason); a partition ending a door's width short
of the outer wall keeps its door where the swing is drawn; tracks are read in grey ink only. Arganiach: no wall on the
contact, "10 Garaż" 34.53 m² (published 35.06), its rear wall and two doors back, the gate GARAGE_DOOR 4.98 × 2.20
(width from the plan gap; height assumed — the printed 225 is not read) cut in geometry, the 90/210 door a door; attic
and main roof unchanged; 23/23 openings cut and two plan gaps omitted with a reason (opening ledger in five states). The
other seven houses are byte-identical. Open: gate height assumed, the garage → 9 door cut 0.84 of a 0.92 m reading, the
flat-roof plate/wall-top flicker (pre-existing).

## Duże przeszklenia i otwory ogrodowe (STAGE BUILDPLAN N8-03B / FIX-06B)

Status: **DONE (częściowo) — solver 2.14.0, czytnik metryk 1.5.0, bez APK.** Report
`stage-reports/STAGE_BUILDPLAN_N8_03B_GLAZING_AND_GARDEN_OPENINGS.md`, numbers `stage-reports/artifacts/analyzer-n8-03b/`.
Two causes, two fixes. Rarytasy: widths and positions were right; the plan's door symbols were not read — a leaf
shorter than its gap (230/230 and both 150/230: leaf ≈0.8 m + fixed light) — so 230/230 was a one-pane window and the
150s one full-width leaf (`doorLeafFound` tests only an arc of the gap's radius). Goździkowce: the metric reader dropped
the 300/230 ring (width read, height 230 refused on the mean bound only), so the garden glazing was an assumed
2.97 × 1.30 window on 0.90; 180/230 had one leaf where two are drawn. Fixed generally: a ring half refused only on
stability or mean, its other half passing, is read where a sibling ring on the sheet reads that half outright with the
same text (`corroborateHalfBySibling`); on the ground storey an opening to the floor wider than a door with a leaf drawn
shorter than the gap — beside a fixed light, or two leaves meeting — is a GLAZED_DOOR filled with the leaves and light
as drawn (`drawnLeaves`, pivot at the face or in the wall, leaf length fitted to the arc's ink). Rarytasy: three
terrace doors with leaf + light; Goździkowce: 3.00 × 2.30 glazing from the floor (printed), a pair of leaves. A01: both
180/220 now pairs (two arcs on the ARCHON plan). Five houses byte-identical; all 8 validate with 0 WALLS_OVERLAP, 0
compiler diagnostics, every opening cut. Open: pane division of multi-panel glazings (Rarytasy 400, Goździkowce 300:
one pane, the elevations show two — no source the solver reads gives it, and no single threshold fits the corpus),
Goździkowce 100/150 still a door (glazing lines at the light-line cut), its side 200/230 and 290/100 unread by the
reader's gates, its elevations unregistered (no ridge datum).

## Sasanki 3: kosze dachowe i drzwi poddasza (STAGE BUILDPLAN N8-03C)

Status: **DONE — solver 2.15.0, bez APK.** Report `stage-reports/STAGE_BUILDPLAN_N8_03C_ROOF_VALLEYS_AND_ATTIC_DOOR.md`,
numbers `stage-reports/artifacts/analyzer-n8-03c/`. FIRST_BAD: the wing's planes stopped on correct valleys (N8-01), but
the main gable was emitted whole as a legacy GABLE (rectangular holes only), so 15.6 m² of the main slope stood inside
the wing's attic; every wall under it was cut to it (the shared attic wall 1.65 m at the door), and the door gate,
running before the wing roof is known, measured the main slope only and refused the 0.94 m door to room 8. Fixed
generally (`v2/valley-cut.ts`): where a wing's roof runs into the main gable along valleys, the gable is stated as its
planes with the legacy top surface, the slope under the wing cut back to the wing's valleys (two pieces where they meet
on the main ridge), two VALLEY creases with stated segments; the walls it caps follow its planes, a wall across the cut
the wing's; refused (gable kept, named) for overhang, edge members or valleys whose ends the two surfaces do not share.
The shared-wall doorway is decided against the roof as built. Sasanki: no double roof, the shared wall rises under the
wing roof (3.8–5.1 m at the door), door cut, 23/23 openings. Rarytasy (same cause): 11.45 m² double roof → 0, its
party wall's top under the garage roof. Six houses byte-identical; all 8 validate, 0 WALLS_OVERLAP, 0 diagnostics.
Open: main-roof rooflights cut plumb (planes take vertical cuts), the cut refused under an eaves overhang, the attic
door's 2.10 m height a convention.

## Arganiach: pustka nad salonem (STAGE BUILDPLAN N8-03D1)

Status: **DONE — solver 2.16.0, bez APK.** Report `stage-reports/STAGE_BUILDPLAN_N8_03D1_ARGANIACH_VOID_SLAB.md`,
numbers `stage-reports/artifacts/analyzer-n8-03d1/`. FIRST_BAD: no solver stage read a void in a floor — the attic
plan's uniform grey "void over the living room" block (77 × 137 px, 2.06 × 3.66 m) was folded into the hall by the
interior reading and the slab carried the stair hole only. Fixed generally (`v2/slab-void.ts`): on every upper storey a
region its plan fills with one flat achromatic tone well below its floor fill, solid but for printed words, ≥ 1.5 m² and
≥ 0.9 m wide, over a storey below and clear of the stair hole, is read as its traced outline (rectilinear, staircase
dropped) through the storey frame and cut from that storey's slab beside the stair hole, an edge within 0.1 m of the
slab edge taken to it; refusals are named. Arganiach: 2.063 × 3.694 m void, vertical rays 0/2808 hit inside, 0/965 miss
beside; the stair hole unchanged. Seven houses byte-identical; all 8 validate, 0 WALLS_OVERLAP, 0 diagnostics. Open:
the hall room still spans the void (room division is the next stage), no railing round the void.

## Poddasza: podział pomieszczeń Arganiach i Trytomach (STAGE BUILDPLAN N8-03D2)

Status: **DONE — solver 2.17.0, model schema 1.7.0, bez APK.** Report
`stage-reports/STAGE_BUILDPLAN_N8_03D2_ATTIC_ROOM_SEGMENTATION.md`, numbers `stage-reports/artifacts/analyzer-n8-03d2/`.
FIRST_BAD: the partition bands were read; the doors between them were not — a door's leaf drawn shorter than its gap
(the swing test took the gap as radius), jambs of one door split by a rounding bucket when one piece runs into a
carcass, a door at a free end of a piece already anchored or already a jamb, a door at a block's side, a door between
the faces of two parallel partitions whose ends meet; and a room surrounding a slab opening could not leave it out.
Fixed generally (`v2/interior.ts`): short-leaf swing (arc and a thin leaf line, best fit), band-overlap pairing with the
furthest-reaching jamb (never a block outline), end doors at any free end and at block sides, staggered-ends doors,
upright-only room numbers; the stair hole and voids (`voidOnSlab`, the slab's own polygons) bar the flood and become
`Room.holes` (schema 1.7.0: migration, validation, compiler, reseal, Android bundles regenerated). Arganiach attic
4 → 6 regions (2+3 and 1+8 have no drawn wall), no room floor over the void or the stair hole; Trytomach attic 5 → 8
(1+2 open). Roofs, slabs, exterior walls and openings byte-identical in all 8 houses; no interior door lost; A01,
Goździkowce and Cieszynianka gain rooms the plans draw. Open: attic room numbers mostly unread; labels that came from
rotated readings are gone; the analyzer contract fixtures stay stale (since solver 2.6.0).

## Audyt systemowy po N8 (STAGE BUILDPLAN N9-00)

Status: **DONE — audyt, bez zmian produkcyjnych** (baza `0d03d60`, solver 2.17.0, model 1.7.0, czytnik 1.5.0).
Report `stage-reports/STAGE_BUILDPLAN_N9_00_SYSTEM_AUDIT.md`, artefakty `stage-reports/artifacts/analyzer-n9-00/`.
Finding: the formal verdict (`modelCompleteness`) reads only bodies against the analyzer's own decomposition, the
layout gate and command refusals; every source comparison the solver computes (view audit, cross-view residuals,
facade alignment, compiler diagnostics) is outside the decision path, and the relations that would catch the N8
classes (roof layers, wall over blank paper, storey outline, section slabs, room numbers) do not exist. Replay of
the 8 houses: 11/32 elevations unregistered, 10/14 registered cross-checks DISAGREES, 46 % of metric evidence
unattached, no house PARTIAL, Rarytasy COMPLETE with 4/4 DISAGREES. Schema 1.7.0: migration idempotent on 22/22
inputs, candidates replay; the analyzer-contract fixtures are stale since solver 2.3.0 (additive changes only, not
refreshed). Proposal for the owner's decision (not started): N9-01 technical/fidelity split, SOURCE_UNCHECKED budget,
and three relations (single roof layer, wall ink support, storey outline).

## Systemowy werdykt jakości modelu (STAGE BUILDPLAN N9-01)

Status: **DONE — diagnostyka, bez zmian geometrii** (baza `3a625f1`; solver 2.17.0, model 1.7.0, czytnik 1.5.0
bez zmian; usługa analizy 1.3.0). Report `stage-reports/STAGE_BUILDPLAN_N9_01_SOURCE_FIDELITY_GATE.md`, artefakty
`stage-reports/artifacts/analyzer-n9-01/`. Every run now returns `assessment` on three axes kept apart: technical
validity (program refusals, re-validation, compiler diagnostics, exterior joint errors, replay), the unchanged
decomposition completeness (labelled "reading completeness" in the UI) and source fidelity — relations R1 roof inside
roof (compiled geometry), R3 model walls on the plan's ink, R4 drawn storey outline beyond the modelled one, R5
registered elevations (stable disagreement, model-anchored agreement) — each PASS / CONFLICT / UNCHECKED with its
measurement and tolerance, plus a SOURCE_UNCHECKED budget. A conflict never withdraws the 3D model. 8 houses through
production `runAnalysis`: candidate, model and scene hashes identical to the base; Rarytasy (COMPLETE) has 3 elevation
conflicts, Trytomach 1, Sasanki 2; R1/R3/R4 no conflict today; R1 reports 15.60 m² / 11.45 m² of double roof on the
pre-N8-03C models. Web panel and Android result screen show the three axes; reviewed contract snapshot
`analyzer-contract-current/` (legacy 2.3.0 kept), Kotlin JVM contract tests pass; APK and device NOT_RUN; false-alarm
rate on a real holdout NOT_MEASURED.

## Rejestracja elewacji na niezależnych osiach (STAGE BUILDPLAN N9-02A)

Status: **PARTIAL — diagnostyka, bez zmian geometrii** (baza `f113a7b`; solver 2.17.0, model 1.7.0, czytnik 1.5.0
bez zmian; usługa analizy 1.4.0, `assessment` 1.1.0, addytywnie). Report
`stage-reports/STAGE_BUILDPLAN_N9_02A_ELEVATION_REGISTRATION.md`, artefakty `stage-reports/artifacts/analyzer-n9-02a/`.
`assessment.elevationRegistration` judges every elevation on SIDE / ALONG / VERTICAL / SCALE apart, from source anchors
(publisher labels, label elimination, multi-column wall bands with sky/paper excluded and outline-cut bands refused,
printed ridge datum at the drawn apex with chimneys excluded, drawn ground against terrain or plinth); plan spans and
the solver's registration are marked shared with the model. FIRST_BAD: F1 side from height-scale width (8 views), F2
no ridge → one-column band (2), F3 ground failure drops a sound along axis (2), F4 extent is not the building (reported).
32 elevations: UNREGISTERED 12 → 10, FULL 9 → 10; checkable slots 198 → 196 (+15; −17 for Trytomach FRONT, whose solver
registration is contradicted 8.5 % by two agreeing bands). Goździkowce 0/4. Frozen controls (Kruszczyki, Lipienniki):
0 gains, 0 false acceptances; Skalnice fails at the solver. Synthetic Larchfield exposes a −9.5 % solver front/rear
registration (reported, not fixed). 8-house hashes identical to N9-01; R1–R5 statuses unchanged. Diagnostics do not feed
the solver; R6 / N9-02B not started. Targeted tests pass; the 12 known TS failures unchanged from the base; APK NOT_RUN.

## Kotwice fasady i spójność R5 (STAGE BUILDPLAN N9-02R)

Status: **PARTIAL — spójność R5 naprawiona, ekstraktor badawczy nie wdrożony** (baza `10bdce8`; solver 2.17.0, model
1.7.0, czytnik 1.5.0 bez zmian; usługa analizy 1.5.0, `assessment` 1.2.0, addytywnie). Report
`stage-reports/STAGE_BUILDPLAN_N9_02R_FACADE_SOURCE_ANCHORS_AND_R5.md`, artefakty `stage-reports/artifacts/analyzer-n9-02r/`.
R5, `elevationRegistration` and `sourceUnchecked` now share one adjudication of each elevation's axes (VALID / SPAN_ONLY
/ DISPUTED / UNAVAILABLE, with the contradicting measurement). Every R5 check declares the axes it needs; a disputed
required axis makes the view UNCHECKED / REGISTRATION_DISPUTED with its raw residuals kept, and the width check is
CIRCULAR on span-registered views. 32 elevations: R5 CONFLICT 6 → 2 (Trytomach FRONT, Rarytasy LEFT, Sasanki FRONT/REAR
stood on disputed axes; Rarytasy FRONT/REAR keep genuine conflicts), comparisons executed on valid axes 85 (of 139 raw),
independent 0. 8-house hashes identical; classes, R1/R3/R4, technical validity and completeness unchanged. The research
facade-anchor reader (`assessment/facade-anchors.ts`, not wired) scored 18/0/0/12 on a fresh frozen synthetic holdout
(N9-02A band reader 8/3/10/9) but refused 44/44 real ARCHON views (background trees, white clouds), so it is not in
production. Web and Android show the comparison counts; e2e opens the model under CONFLICT and UNCHECKED. N9-02B / R6
not started; APK NOT_RUN.

## Wspólna rama i tolerancje (STAGE BUILDPLAN LINK-F1)

Status: **PARTIAL** (baza `ed4008c`; layout 1.2.0 → **1.3.0**, solver v2 2.17.0 → **2.18.0**; model 1.7.0, czytnik
1.5.0, usługa analizy 1.5.0, `assessment` 1.2.0 bez zmian). Report
`stage-reports/STAGE_BUILDPLAN_LINK_F1_SHARED_FRAME_AND_TOLERANCES.md`, artefakty `stage-reports/artifacts/analyzer-link-f1/`.
The base plan was mapped two ways: bodies through the 03R chain ladder, walls/gaps/openings/stairs through the linear v2
frame; they parted by up to 0.17 m (Rarytasy X), 0.12 (Goździkowce X), 0.10 (Jarzmianki Y). FIRST_BAD: the ladder
pinned lines with DERIVED chain fill-ins (the chain's own scale × pixels, nothing printed), with a tick 5.5 px off its
line, and with weak corrected readings contradicting the overall dimension by 3–4 px; and Jarzmianki's Y registration
stated a 1 % anisotropy from two 30 px anchors. Change: `axisLadder` pins a line only with a printed statement that
agrees with the longer ones to within its pixel uncertainty (2 tick localisations + the tick's miss of the line + 0.5 cm
per printed number), else it is a REJECTED anchor with its residual (`WorldFrame.ladders`, registration step);
`sheetScale` gives the sheet one scale unless the anchors prove a stretch beyond both axes' uncertainty. 8 houses through
production `runAnalysis`: Rarytasy's garage moves onto its drawn faces (−0.149 / −0.087 m) with its party wall and front
openings; Goździkowce's recess consistent with the frame; Jarzmianki's ladder no longer collapses a wall; Arganiach gains
one real drawn partition; openings counts and hosts unchanged in 8/8, replay byte-identical, 0 refusals; NEW: Sasanki
2 × GAP 5.4 mm party wall ↔ slab (the pre-existing class Marcówki already shows at 2.5–4.2 cm), Trytomach +2 roof mesh
warnings, +2 elevation comparisons out of tolerance in Trytomach and Rarytasy. The literal one-map variant (v2 through
the ladders) was measured and NOT adopted: it flips half-pixel readers (Sasanki garage gate → window, Arganiach
door/window, Jarzmianki attic door). Targeted tests: reconstruction 1205/1205, analysis-service 199/199; app and
architecture failures identical to the base. F2 / N9-02S not started; APK NOT_RUN.

## Bezpieczne domknięcie wspólnej ramy (STAGE BUILDPLAN LINK-F1B)

Status: **PARTIAL** (baza `514f96a`; solver v2 2.18.0 → **2.19.0**; layout 1.3.0, model 1.7.0, usługa analizy,
`assessment` bez zmian). Report `stage-reports/STAGE_BUILDPLAN_LINK_F1B_SAFE_SHARED_FRAME.md`, artefakty
`stage-reports/artifacts/analyzer-link-f1b/`. One invertible plan map: `AxisLadder.map/.px` (strictly rising,
sheet scale beyond the outer lines) carries the base plan's walls, gaps, openings, stairs, blocks and the aligned
storeys, the same ladders as the bodies (round trip ≤ 1 µm on all 16 plan frames). FIRST_BAD reproduced with a 49-phase
probe (±2 px): the overhead-door tracks reader stepped in metres at a mean mpp (Sasanki gate 21/49 phases on the
shared map), the door-arc reader iterated hypotheses in metres (Jarzmianki attic door 6/49 even in the base), the leaf
reader sampled the host's predicted band ~10 px off the drawn one (Rarytasy front door 0/49), and the slab edge used
the house wall's face where the party wall carries it (Sasanki 5.4 mm × 2, Marcówki 44.6 / 21.5 mm). Fix: readers on
the raster's pixel grid about the drawn wall band (`drawnWallBand`, `symbolFrame`), bounds from mapped pixels widened by
their 2 px uncertainty only after the in-bound hypotheses; party contact slack from the anchors' tick miss; interior
read to the party wall's own face; outer-wall ink beyond a modelled face is no partition; `supportedSlab` ends a slab
on the face of the wall that carries it. All probed gaps 49/49 phases. 8 houses, production `runAnalysis`, one pass:
gate, attic doors and Rarytasy door stay doors, Arganiach `rear-2-2` WINDOW → DOOR (leaf and arc drawn), Goździkowce
−4 phantom doors / −8 phantom walls, party↔slab GAPs closed; replay byte-identical, 0 refusals; exterior ERROR 17 → 13
but **2 new** (Cieszynianki pocket coplanar 0.58 m², Rarytasy party wall ↔ attached roof 0.003 m³) — criterion
"no new technical ERROR" not met. Also: Jarzmianki roof sliver/non-manifold WARNINGs (rooflight edges 1 µm apart, the
same mechanism as Trytomach's), Rarytasy `chimney-1` no longer confirmed on a render (block now on its drawn place),
a new R5 CONFLICT in Arganiach (rear-2-1 now paired with the elevation's window). Tests: reconstruction and
analysis-service all green (wall-strip 005Q: versioned delta, the frozen record untouched); one new red app test
(Android legacy-member: Larchfield's phantom `INTERIOR_WALL` family is gone — OWNER decision). F2 / N9-02S not started;
APK NOT_RUN.

## Spójny model po imporcie (STAGE BUILDPLAN LINK-F1C)

Status: **PASS** (baza `d9bc4ef`; solver v2 2.19.0 → **2.20.0**; compiler rules changed, model 1.7.0 and analysis
service unchanged). Report `stage-reports/STAGE_BUILDPLAN_LINK_F1C_COHERENT_IMPORT.md`, artefakty
`stage-reports/artifacts/analyzer-link-f1c/`. FIRST_BAD: (1) a wall top that follows roof planes was ruled face to
face and rose through a valley crossing its thickness (Rarytasy shared wall — F1B's new ERROR — plus two older
Rarytasy and one Sasanki ERROR of the same mechanism); (2) the roof compiler kept cut lines 1 µm apart (two rooflights
of one row) and cut a hairline band (Jarzmianki, Trytomy slivers / non-manifold); (3) on a wall between faces an
opening drawn up to the abutting face was emitted 0.12 mm from the wall end, its reveal in the neighbour's face
(Cieszynianki coplanar pocket walls). Fixes: lowest underside across the section over the valley band; cut lines
within 0.1 mm welded; a stated 5 cm jamb at such a face (a printed width kept, the opening moved instead). Contract:
`quality.byFamily`, `counts.assetsByDocument`, `sourceUnchecked.counts.byKind` checked as dictionaries (keys are data,
member and value type required). 8 houses, one production pass: families, hosts, walls as F1B in 8/8; replay
byte-identical, 0 refusals; exterior ERROR F1 15 → F1B 13 → F1C 8, none new (the F1B report's "17" for F1 was a
miscount); Jarzmianki/Trytomy roof warnings 0. Jarzmianki phase alternatives: same drawn symbol, door position/width/
host from the gap only. Limitations: elevations still registered linearly while the plan uses the chain map
(Arganiach rear-2-1 NOT_CONFIRMED, Rarytasy east-5-0 NOT_CHECKED); Cieszynianki's printed 220/240 unmatched by the
reader (window 2.034 m with jambs); Marcówki balcony ↔ fascia (2 ERROR since F1) explained, not fixed; Rarytasy
chimney-1 NOT_CONFIRMED. Tests: geometry 117/117, reconstruction 1231/1231, analysis-service green; architecture 11
and apps 6 failures all pre-existing. F2 / N9-02S not started; APK NOT_RUN.

### APK F1C dla OWNER-a (STAGE BUILDPLAN APK-F1C)

Status: **DONE — APK 1312 (`0.1312.0-owner`), solver 2.20.0, z commita `b4aa5d2`.** Report
`stage-reports/STAGE_BUILDPLAN_APK_F1C_OWNER.md`. arm64-v8a, `com.buildplan.preview`, cert SHA-256 `6e48fac4…ca0da`
(update over 1311), APK SHA-256 `2e0171f8…429d5`, 39 958 890 B. Local analyzer embedded and rebuilt fresh: 8/8 assets
match the manifest, F1C markers present. Smoke test on the APK's assets (live Marcówki, Node 22 host): done, solver
2.20.0. Delivered as a session attachment. No build-process changes. Phone/emulator NOT_RUN (no device in session).

### Rozpoznanie obrazów i znaczenia wymiarów (STAGE BUILDPLAN SOURCE-01)

Status: **DONE — APK 1313 (`0.1313.0-owner`), usługa 1.6.0, solver 2.20.0 bez zmian.** Report
`stage-reports/STAGE_BUILDPLAN_SOURCE_01_IMAGE_UNDERSTANDING.md`, numbers `stage-reports/artifacts/analyzer-source-01/`,
preregistration `748d7cb`. First wrong decision: gallery interiors became `PERSPECTIVE_RENDER` and got a "solved"
exterior camera (10 in the 8 houses, 54/54 on 10 held-out houses). Now a local encoder (MobileNetV4-conv-small,
Apache-2.0, built from pinned timm weights by `tools/fetch-image-role.mjs`, no weight in Git) + linear head reads six
content kinds and may only VETO a reader (never adds one); on 10 held-out TEST houses: 0/270 pixel errors, wrongly
admitted 54 → 0 with no drawing coverage lost, adversarial captions 1134 → 20. Eight houses: models and scenes
byte-identical, interior cameras 10 → 0, 60 pictures refused, 0 wrong. `thin-body` weighs printed values only
(DERIVED/origin-less → NOT_PRINTED). `result.sources` + web/Android "Arkusze źródłowe": the real sheet, claim vs
pixels, outcome and why, every number with crop, line, read/accepted value, printed/derived, use and model element.
Limits: agent labels, ARCHON only, phone cost not measured, wall thickness not its own kind, sides not re-evaluated.

### Bryły, dach i podgląd odczytu na żywo (STAGE BUILDPLAN SHAPE-LIVE-01)

Status: **DONE — APK 1314 (`0.1314.0-owner`, commit `80d5612`), usługa 1.7.0, solver 2.21.0.**
- Report `stage-reports/STAGE_BUILDPLAN_SHAPE_LIVE_01.md`; numbers in `stage-reports/artifacts/analyzer-shape-live-01/`.
- **First wrong decision** on three attic houses: the highest datum the reader managed to read (the eaves or the attic
  floor; the ridge label refused by the OCR gates) was taken for the ridge, so the roof sank below the walls.
- **Fixes:**
  - a datum with the section's drawn roof standing above it is not the ridge, and never becomes a storey;
  - the ridge is measured where the section draws it (two flanks at the stated pitch, on the printed datums' scale,
    `SOURCE_DERIVED`): 8.23/8.25/7.30 m against unread 8.29/8.26/7.33;
  - the ridge axis is taken from the views' rise when nothing else decides (Willa Maja: pyramid → hip);
  - a top-storey return outside every roof is no longer capped into a spike.
- **Results:**
  - DEV Arlety, Jabłonki, Miniaturka, Willa Maja fixed;
  - holdout Lipienniki (never diagnosed): eaves −2.05 → 3.22 m;
  - holdout Aurory and Kostrzewy unchanged;
  - 8 DEV houses byte-identical.
- **Live preview:**
  - `source.v1` events: the sheet by the SHA-256 of the run's bytes, marks CANDIDATE/READ/ACCEPTED/REJECTED, real
    element ids, and counts;
  - the job-private copy of each sheet is removed with the run;
  - Android: a fixed source panel, paged readings, crop zoom, "Pokaż w modelu", and pictures shown only on a SHA match;
  - on the APK assets on a live page: first sheet at 13.4 s, done at 282 s, 129/129 copies verified.
- **Android visual and update install: NOT_VERIFIED** (no device).
- **Remaining:**
  - Dalie's front door, window and canopy (the gate is a DOOR);
  - Jabłonki's rear gable wing (its returns float);
  - overlapping rooflight readings (Miniaturka and Jabłonki now PARTIAL);
  - Aurory's ridge axis and gate.

### Cały dom z zewnątrz (STAGE BUILDPLAN EXTERIOR-COMPLETE)

Status: **WORK_IN_PROGRESS** — kryterium odbioru niespełnione; kampania trwa.
- Raport `stage-reports/STAGE_BUILDPLAN_EXTERIOR_COMPLETE.md`; dziennik `stage-reports/EXTERIOR_COMPLETE_LOG.md` (E0–E15);
  zamrożona ocena `stage-reports/artifacts/exterior-complete/` (13 DEV, 8 regresji, holdout H2 zapieczętowany).
- **Ostatnia dostawa testowa: APK 1322** (`0.1322.0-owner`, uniwersalny, SHA-256 `342ea3c7…634303d4`, ten sam podpis
  `6e48fac4…ca0da`; analizator `242917f8…2e6be6a3`, solver 2.31.0, czytnik 1.12.0; kod `572b875`).
- **v3.46 / E15 (dostawa 1322): wiarygodny pomiar i końce wymiarów.** Nowe scorery obok historycznych (rzędne, kąty
  i wymiary pionowe per znak; opis → własny otwór jeden-do-jednego; role widoków w trzech warstwach; 21 kontrprób).
  Poprawki ogólne: kształt dachu przeżywa odrzuconą rejestrację (Bakopy: skrzydło płaskie → dwuspad), wymiary pionowe
  przekroju czytane napis → linia → końce → rozpiętość (DEV 3 → 39/59, EVAL 1 → 14/22, 0 błędnych), jeden opis — jeden
  otwór, porażka zachowuje werdykty zawartości. Regres 1321 → 1322: 31/33 bez zmian, Bakopy i Zefiranty zmienione
  (koszt nazwany: lewe okno tylne Bakop z konwencji). Bramki: role i rzędne spełnione; kąty, cyfry opisów, przypisanie
  i pokrycie wymiarów pionowych nie. Wiadome błędy: poziom poddasza Ciesz +2,93 zamiast +3,34, dwa okna Ciesz.
  `research/reading-v346/`.
- Poprzednia: **APK 1321** (`0.1321.0-owner`, SHA-256 `8c0f28e8…8d12a8ea`, ten sam podpis `6e48fac4…ca0da`;
  analizator `2b621b67…fb94337c`, solver 2.29.0, czytnik 1.11.0; kod `4328439`).
- **v3.45 / E14 (dostawa 1321): czytanie rysunków.** Zbiór 33 projektów z niezależnymi adnotacjami (DEV 23 nie-ślepe,
  EVAL 10), PRZED/PO na świeżej ekstrakcji: rzędne przekrojów DEV 51 → 109/110, EVAL 24 → 44/46 (błędne 17 → 0 i 5 → 0);
  kąty dachu 0 → 12/22 i 0 → 2/7; opis otworu → otwór DEV 28 → 33/57, EVAL 20 → 22/81; numery pomieszczeń (EVAL ślepe)
  6 → 25/61. Bramki: role widoków spełnione; przypisanie miara → cel ≥ 95 % niespełnione; liczby ≥ 98 % przy ≥ 90 %
  pokrycia tylko dla rzędnych. Sprawdzarka 34 → 39/70. Wiadome błędy 1321: dach płaski skrzydła Bakop, wysokości dwóch
  okien Ciesz z elewacji. `research/reading-v345/`.
- Wcześniejsza: **APK 1320** (`0.1320.0-owner`, arm64-v8a, SHA-256 `a7a479bb…de287196`, ten sam podpis
  `6e48fac4…2b921ca0da`; analizator `565b53d0…5a22eb46`, solver 2.28.0, czytnik 1.9.0; kod: commit z tym wpisem).
  Poprzednie: 1319 (`82878c7`), 1318 (`a79bcea`), 1317 (`cf6a8d9`).
- **E13 (dostawa 1320):** E12b wdrożone po sprawdzeniu każdego z 71 zmienionych otworów (50 poprawa, 11 przyczyna
  naprawiona, 4 poprawne, 3 konwencja, 3 otwarte); oś kalenicy z widoków (Aurory: błędy 1 → 0), okna francuskie na
  piętrze bez płyty przed nimi, drzwi balkonowe przed płytą; piętra na wydrukowanych poziomach (Aurory, Willa Maja,
  Sasanki); kapinos okapu nie jest głowicą ścian; teren ze znaku, od którego strona mierzy wysokość; zasięg z elewacji
  sprzeczny z wydrukiem nie ustawia parapetu. Pętla AI wg kontraktu v3.42 (badanie, nie APK): Goździkowce
  ZAAKCEPTOWANE (kalenica 8,36 = wydruk, 8,68 = strona), Azalie ODROCZONE (zmiana drzwi bez kontroli), Zefiranty
  ODRZUCONE (utracone okno dachowe), błędna pewna odpowiedź ODROCZONA; koszt 0,61 $ z 5 $. Sprawdzarka 34/70
  (35 w E12 liczyło okna francuskie piętra jako wejście). Wiadomy błąd: drzwi na balkon tylny poddasza Zefirantów
  są oknem (balkon niebudowany); przód garażu Zefirantów — przyczyna znaleziona, nienaprawiona.
- **Zefiranty G2 wer. 2 (ujawnione przez OWNER-a, DEV, nie ślepy test; E11):** z braku modelu (1318, zachowany) do
  modelu: skala rzutu SUPPORTED, dach kopertowy 38° z krótką kalenicą (8,16 przyjęte; przekrój +8,55 nieczytelny),
  4 okna dachowe w połaciach. Brakuje: garażu z własnym dachem, niższych dachów, lukarn, koszy, kominów.
  **Kostrzewy — regres w 1319** (wnęka ganku, drzwi wejściowe) — przyczyna znana, otwarte.
- **E12 (po audycie 1319, punkt kontrolny bez APK):** regres Kostrzew naprawiony (boki wnęki z ościeży, drzwi wróciły);
  w Murajach i Trytomach usunięte „wnęki” w zewnętrznej połowie muru (płyta, balustrada, posadzki, zwroty); każdy
  przebieg zapisuje `program.json` i diagnostykę kompilatora; `regress.py` widzi utratę i dodatki element po elemencie.
  Pomoc AI („drugie spojrzenie”, badanie): Haiku 5.5 20/21 za 0,014 $, Opus 5.5 21/21 za 0,47 $ na 7 pytaniach DEV
  (nie test ślepy); odpowiedź AI to sugestia, faktem staje się tylko po niezależnej kontroli. Zefiranty: przyczyny
  braków obrysu znalezione (przód garażu, wykusz), poprawka następna.
- **Bakopy (ujawnione przez OWNER-a, DEV):** dach główny nad garażem i dojściem, skrzydło z dachem poprzecznym,
  kalenica 6,28, jedna brama (E9); od 1319 fałszywy pas attached-2 nazwany i niebudowany (NOT_A_BODY), 0 odmów,
  „płaski dach” OWNER-a nieodtworzony (potrzebna proweniencja przebiegu). Otwarte: przeszklony szczyt skrzydła, przeszklenie tylne 2,9 zamiast 2,3,
  słup i lamele dojścia, pergola, paleta drewno/szary.
- **Wynik:** sprawdzarka 25/70 (E0) → 32/70 na pełnej ścieżce produkcyjnej; Pod Miłorzębem i Modrzewnica nadal bez
  modelu. W 1319: 36/70 (balustrada Muraj). Regresja 8: bez cofnięć po obejrzeniu tablic; a01 dało przyczynę E4.
- **E4–E5 (w 1316):** wykończenie ścian per kondygnacja; elewacja pary bliźniaczej rejestrowana na segmencie;
  skrzydło drzwi z listwą szkła. Sprawdzarka 35/70.
- **Interfejs Androida: NOT_VERIFIED** (brak urządzenia); czasy tylko z hosta.
- **Otwarte:** zadaszenia wejść, okna dachowe, kominy, lukarny, skrzydła, oś kalenicy Aurory, głębokość i wcięcie Muraj, drzwi w ganku Kostrzew, skala rzutu Miłorzębu i Modrzewnicy.
