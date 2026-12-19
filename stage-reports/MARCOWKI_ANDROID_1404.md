# Marcówki · Android 1403 i 1404

**Do instalacji na S25 Ultra przeznaczony jest plik BuildApp-1404-arm64.apk.** Zrzuty ekranu pochodzą z próby na 1403. Na końcu raportu opisano dwie poprawki po tej próbie.

## Jak sprawdzić zmiany

1. Po instalacji sprawdź wersję 0.1404.0-owner. Otwórz Marcówki. Większy dom w lewym rogu, nazwa i strzałka tworzą jeden obszar dotyku. Rozwija się dotychczasowy wybór domów z dostępem do analizatora. Długie przytrzymanie nadal zmienia tryb gościa.
2. Z menu z trzema kropkami wybierz **Działka i ogrodzenie**. Wypróbuj koło, kwadrat i prostokąt. Przeciągnięcie krawędzi na rzucie przełącza na kształt własny. Można też wskazać stronę i korygować wymiar o 0,5 m. Zmiana trafia do sceny po zatwierdzeniu. Jeżeli trzeba, aplikacja włącza „Żywy dom” i widok ze scenerią.
3. Oddal cały dom dwoma palcami, żeby zobaczyć płot. Dotknij skrzydła bramy na końcu podjazdu. Drugie dotknięcie odwraca ruch. Na kole brama przesuwa się po łuku. Na pozostałych działkach jedzie po linii prostej. Do wytyczenia podjazdu potrzebne są rozpoznane drzwi garażowe.
4. Wybierz **Kinowy** i ręcznie ustaw noc. W **Oświetleniu domu i działki** zmień barwę od bursztynu do chłodnej lub lawendowej. Kolor obejmuje także wnętrze. Włączniki sterują grupami na zewnątrz. Klosze na słupkach i punkty w kostce mają wspólny obwód. Działka, barwa i wyłączone obwody są zapamiętywane osobno dla domu.
5. Otwórz garaż i okno dachowe. Zdejmij dach, obejrzyj wnętrza i przejście przy schodach. Na złożonym dachu krokwie i łaty są ukryte. Widać je w czasie montażu. Przy śniegu powierzchnie dachów, balkonów, podestów i tarasów mają osobną warstwę o grubości zależnej od nachylenia i rodzaju powierzchni. Na podjeździe zmienia się kolor.
6. Przy bezchmurnym niebie obniż kamerę i obróć ją w stronę światła. Nad linią horyzontu pojawiają się dwa grzbiety gór oraz tarcza źródła kierunkowego, nocą w barwie księżyca. W trybie zegara zachowano wyliczoną pozycję ciał niebieskich. Przy zachmurzeniu i gdy źródło jest pod horyzontem tarcza znika.

## Koszt renderowania i granice rozwiązania

- Dym ma 18 warstw na wylot. Oblicza je shader na jednej siatce z jednym parametrem czasu na komin. Zegar celuje w 60 aktualizacji na sekundę. Przy oszczędzaniu energii i przegrzaniu limit spada do 20. Zmniejszenie ruchu wyłącza efekt. W trybie bezczynności dach faluje co 15 sekund, pierwsza fala zaczyna się po 5,5 sekundy czasu animacji. Gesty, statystyki i ograniczenia systemu mogą wstrzymać ten zegar.
- Ogrodzenie, jego klosze, podjazd, świetlne kostki i brama to maksymalnie pięć dodatkowych wywołań rysowania. Na okrągłych Marcówkach jest 45 słupków i 11 040 trójkątów ogrodu wraz z bramą i podjazdem. Klosze i kostki korzystają z emisji bez ustawiania osobnej lampy z cieniami przy każdym słupku.
- Każde piętro zajmuje 160 × 160 pikseli we wspólnej teksturze RGBA8. Obrys pokoju ogranicza zasięg jego lamp. Wierzch stropu przyjmuje światło tylko na wysokości podłogi w obrębie pomieszczeń. Krawędź i spód fundamentu nie dostają emisji. Kinkiet garażowy rysuje dwa stożki na licu muru zamiast dwóch świateł stożkowych przechodzących przez ściany.
- Jest to przybliżenie w czasie rzeczywistym. Dokładność zależy od obrysów pokoi i poprawnie opisanych poziomów. Pozostałe reflektory zewnętrzne nadal mają uproszczone cienie. Góry generuje funkcja kierunku w teksturze tła. Śnieg ma stałą geometrię na powierzchni, nie symuluje zsuwania ani gromadzenia. Barierka bazuje na rozpoznanych stopniach i sąsiednim stropie. Działka i jej wymiary są wizualizacją. Nie zmieniają danych projektu, kosztów ani wyników analizatora.

## Sprawdzenie

- Próba JVM obejmowała 135 plików scen z aplikacji i po cztery ustawienia działki, razem 540 układów. W 220 układach znalazła się brama. Dla każdej bramy sprawdzono 11 położeń oraz wszystkie wierzchołki. Liczba wyjść poza obrys wyniosła 0. Największy dodatkowy zestaw ogrodzenia i podjazdu miał 25 296 trójkątów. W 53 scenach były dane do utworzenia mapy światła pokoi, w 133 do nałożenia śniegu, a w 17 do wyznaczenia barierki. To kontrola działania generatorów na dostępnych danych, bez oceny wizualnej wszystkich domów.
- Materiały mobilne przebudowano narzędziem matc. Osobna próba z natywnym Filamentem i backendem NOOP sprawdziła wiązanie tekstur, parametrów oświetlenia ścian i pomieszczeń, szyb oraz dymu. Nie mierzy ona czasu GPU.
- Emulator Android 13 x86_64, 432 × 960, dwa wirtualne rdzenie, 2 GB RAM, TCG i grafika programowa. Bez KVM i bez fizycznego GPU. W 1402 po wyświetleniu domu Android odnotował w próbie z gestem 10 klatek interfejsu, wszystkie spóźnione, z medianą 1650 ms. System zgłaszał też brak odpowiedzi własnych aplikacji. Polecenie gestu nie gwarantuje zmiany kamery. Wyniki gfxinfo dotyczą okna aplikacji i nie określają FPS renderera Filament na telefonie.
- Wersja kodu `4a0118f`. Gradle wykonał `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug` i `:app:previewVersionFile` z numerem 1403. Na 761 przypadków 758 przeszło, 3 pominięto w zadaniach generujących materiały poglądowe. Lint zgłosił 0 błędów i 13 ostrzeżeń. Sprawdzenie zegara dymu obejmuje symulowane odświeżanie 60, 90, 120 i 144 Hz.
- Plik ARM64 ma 54 233 416 bajtów. Weryfikacja apksigner potwierdziła podpis zgodny z wydaniem 1402. Wśród 38 plików zasobów i bibliotek porównanych w obu APK zmieniły się cztery materiały Filamentu. Sceny, biblioteki i lokalny analizator pozostały bez zmian. Pełne pobranie z serwera plików dało identyczną sumę SHA-256. Serwer przyjmuje też żądania zakresowe.

```text
BuildApp-1403-arm64.apk
b707480bb2d6c091bd4a15192612a5e087c11aaf03fe97b3de28639f7973a880
```

## Próba APK 1403 na Androidzie 13

Aktualizacja wariantem x86_64 powiodła się bez czyszczenia danych 1402. Menedżer pakietów zwrócił versionCode 1403. Silnik wybrał OpenGL przez ANGLE i SwiftShader. Na ekranie Marcówek potwierdzono nowy nagłówek, płot z lampkami, podjazd, rozsunięcie bramy po dotknięciu i obrót domu po przeciągnięciu. Po obrocie z drugiej strony widać oba okna połaciowe, bez widocznych łat. Domyślny profil testowy miał skalę animacji systemowych równą 0. Zgodnie z ustawieniem dostępności aplikacja wstrzymała ruch bezczynności i dym, a brama zmieniła pozycję natychmiast. Na ekranie ustawień potwierdzono wybór działki i oświetlenia.

Pierwszą próbę przerwało okno braku odpowiedzi systemowego interfejsu Androida. Powtórzenie przy aktywnym oknie aplikacji z wyłączonymi na chwilę komunikatami systemowymi dało 6 klatek interfejsu w ok. 27 s. Wszystkie spóźnione, mediana 1800 ms. Przywrócono komunikaty. Próby są zbyt krótkie i zakłócone, by mierzyć różnicę między wersjami. Wymagany jest pomiar na fizycznym telefonie z GPU. Do porównania warto użyć tej samej kamery, 30 sekund obrotu z otwartym panelem, a następnie 30 sekund bez dotyku w dzień, w nocy oraz przy śniegu.

W edytorze przesunięcie palcem prawej krawędzi zmieniło okrąg o średnicy 34,4 m na własny prostokąt o wymiarach około 32,2 × 34,4 m. Po zatwierdzeniu obrys ogrodzenia zmienił się w scenie 3D. Na tymczasowym profilu przywrócono ruch w ustawieniach systemowych, potwierdzono falę dachówek i zauważono zbyt mały kontrast dymu na jasnym tle. Po próbie przywrócono ustawienia i wyłączono emulator.

## Poprawki po próbie, Android 1404

Wersja kodu `31066eb` zawiera dwie zmiany względem 1403. Podczas odczytu własnej działki aplikacja zachowuje odległości od środka do granic, które nie zostały przeciągnięte. Zaokrąglanie co pół metra ma zastosowanie podczas edycji. Nowy test sprawdza każdą z czterech krawędzi i trzy cykle zapisu z ponownym odczytem. Dym ma nieco większą średnicę i ciemniejszy środek na jasnym tle. Liczba wywołań GPU pozostała taka sama.

Próbę wizualną przeprowadzono na 1403. W wersji 1404 na telefonie trzeba jeszcze sprawdzić dym, barwę świateł, przejście od dnia do nocy i widoczność śniegu przy otwartych oknach. W żadnej z prób nie potwierdzono 60 FPS na telefonie.

## Weryfikacja wydania 1404

Pełny zestaw Gradle obejmował kompilację, testy jednostkowe, Android Lint i przygotowanie metadanych. Przeszło 759 z 762 przypadków. Pominięto trzy testy generujące materiały poglądowe. Lint zgłosił 0 błędów i 13 ostrzeżeń. Skontrolowano wiązanie parametrów zmienionego materiału dymu w Filamencie. Analiza zasobów APK względem 1403 wykazała jedną zmianę pośród 38 plików w katalogach assets i lib, dotyczącą plume.filamat. Kod zapisu działki znajduje się w DEX.

Wariant ARM64 ma 54 233 608 bajtów. Weryfikacja podpisu potwierdziła zgodność z wydaniem 1403. Plik pobrany w całości z serwera ma taką samą sumę SHA-256 jak lokalny APK. Przetestowano także odpowiedź na żądanie zakresu i pobranie galerii z ośmioma ujęciami.

```text
BuildApp-1404-arm64.apk
b2d08c5ea71d16782a37d0cbfbe33e9f23197082c0c9b71bd2605018554bb940
```
