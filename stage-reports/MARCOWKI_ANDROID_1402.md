# Android 1402 · Wnętrza po zmroku, szyby, elewacje i dach Marcówek

## Jak sprawdzić zmiany

1. Wybierz **Kinowy → Pogoda i pora dnia → Noc**, cały dom i widok frontu. Opuść kamerę poniżej podbitki. Po lewej stronie drewno powinno ciemnieć stopniowo aż do parteru. Obróć dom i obejrzyj listwy od ogrodu.
2. W **⋮ → Oświetlenie zewnętrzne** wyłącz wszystkie grupy, potem włącz tylko skosy od frontu. Na drewnie po lewej światło przechodzi przez linię stropu. Po prawej balkon rzuca cień. Włączenie przedniego balkonu doświetla wejście i bramę.
3. Przybliż listwę, kinkiet lub lampkę i dotknij samej oprawy. Drugie dotknięcie przywraca światło. Każde dotknięcie przełącza grupę opraw. Oddzielnie sterujesz skosami z przodu i z tyłu, oboma balkonami, punktami przy wejściu, kinkietem, słupkami i drzewami. Ogród wymaga opcji **Żywy dom**. Stan grup jest zapisywany lokalnie dla danego domu.
4. Zamknij menu i przy włączonym **Żywym domu** skieruj kamerę na dach z boku. Po pierwszych 12 sekundach aktywnego zegara domu przechodzi fala trwająca 3,15 s. Okres powtórzeń wynosi 39 s. Zegar pomija wejście i zatrzymuje się m.in. przy otwartym menu, oszczędzaniu energii i ograniczonym ruchu. Przy zmianie piętra, izolacji, budowaniu i w statystykach fala jest wyłączona.
5. Powtórz próbę w dzień. Ruch dachówek działa w widokach z pokryciem, ciepłe prześwity i oświetlenie zewnętrzne pojawiają się po zmroku. Wyłączniki na elewacjach nie gaszą wnętrz.

## Co się zmieniło

W 1401 shader rozjaśniał wyłącznie drewnianą okładzinę na piętrze. Koniec siatki był widoczny jako granica światła. Obecnie wszystkie piętra danej elewacji korzystają ze wspólnego układu współrzędnych. Profile LED biegną w połowie głębokości podbitki, pod wewnętrznym obrysem ramy szczytowej. Listwa pod przednim balkonem sięga nad garaż, gdy sąsiadujące podbitki są na tej samej wysokości.

Aplikacja oblicza bezpośrednie oświetlenie powierzchni rozpraszających podczas przygotowania sceny. Źródłami są odcinki listew. Dla każdej próbki kod oblicza odległość, kąty padania i emisji oraz sprawdza przecięcie promienia z uproszczonym obrysem balkonu. Częściowe przesłonięcie długiego źródła daje półcień. Cztery niezależne kanały mieszczą się w jednej teksturze RGBA8 o wymiarach 128 × 96, czyli 48 KiB. Podczas obracania domu i przełączania grup nie trzeba jej ponownie wyliczać. W próbie na modelu kanał przedniego szczytu na nieosłoniętej części ściany wynosił odpowiednio 38, 35 i 32 na 255 w trzech próbkach nad, na i pod stykiem kondygnacji.

Filament dodaje na tej bryle sześć szerokich świateł punktowych ze stożkiem emisji. Uzupełniają oświetlenie przy wystających i ruchomych elementach oraz na ziemi. Wraz z pozostałymi oprawami daje to do 15 zewnętrznych źródeł dynamicznych bez dodatkowych map cienia. Mapa uwzględnia światło bezpośrednie i przesłanianie przez balkony. Nie liczy wielokrotnych odbić, pełnego śledzenia promieni RTX ani cieni każdego ruchomego elementu. Dla innych brył zakłada front i tył wzdłuż osi Z. Źródła bez odpowiedniej podbitki mogą się nie pojawić.

Na największym dachu z pokryciem shader przesuwa grzbiet fali w zależności od miejsca na połaci i postępu ruchu. W Marcówkach każda z 1552 dachówek ma własny rytm, wysokość skoku i oś obrotu. W czasie ruchu bryła pojedynczej dachówki zachowuje kształt. Światło poddasza jest symulowane na warstwie pod pokryciem i widać je przez powstające szczeliny. Dachówki, łaty i obróbki zasłaniają tę warstwę. Ruch nie wymaga oddzielnej encji ani osobnego wywołania rysowania na każdą dachówkę.

## Audyt wnętrz i szyb

W wersji 1401 nocny widok całego domu rozjaśniał samą szybę z obu stron. Współczynnik krycia wynosił 0,78 na powierzchnię, a szyba w tym modelu ma dwie powierzchnie. Po rozsunięciu drzwi lub uchyleniu okna dachowego znikał świecący fragment, odsłaniając ciemny pokój. Źródła światła pokoju kwalifikowały się do włączenia dopiero po usunięciu stropu lub dachu. Od środka ten sam materiał przesłaniał widok na ogród.

- **Światło wnętrza.** W nocy i o zmierzchu lokalne lampy Filament działają również pod dachem i stropem. Zadaszony pokój otrzymuje 76% mocy źródła, odsłonięty do 100%. Są to ustawienia wizualne, nie pomiar natężenia światła. Podłogi, ściany działowe i stropy mają dodatkowe ciepłe wypełnienie. Bezpośrednia zmiana piętra odświeża moc także dla lamp pozostających w scenie. Przy animowanej zmianie dachu dodatkowa jasność zależy od postępu rozbiórki.
- **Widoczne pokoje.** W Marcówkach przy zamkniętym dachu włączono 15 źródeł w 13 pomieszczeniach. Sam parter ma 8 źródeł w 7 pomieszczeniach. Obliczenia wykonano na scenie aplikacji. Limit dla wszystkich budynków wynosi 16 lamp pokojowych. Pierwszeństwo mają pomieszczenia odsłonięte i pierwsza lampa w każdym pokoju. Lampy mają krótki zasięg i działają bez map cieni. Światło może częściowo przenikać przez cienkie przegrody.
- **Strona szkła.** Program cieniujący porównuje kierunek patrzenia z kierunkiem na zewnątrz wyznaczonym z geometrii otworu. Obie powierzchnie szyby korzystają z jednego kierunku. W oknie dachowym uwzględniony jest spadek połaci. Od środka wyłączona jest własna emisja szkła, a krycie wynosi 0,042 na powierzchnię przed uwzględnieniem odblasku przy patrzeniu pod ostrym kątem. Od zewnątrz krycie sięga 0,225. Widać część pokoju za zamkniętą szybą. Ciepła poświata po stronie zewnętrznej działa po zmroku. Rozróżnienie stron obejmuje tryb Kinowy, Realistyczny i Zmierzch. Balustrady mają oddzielne reguły.
- **Ruch skrzydeł.** Każde ruchome skrzydło osłabia własny odblask w miarę otwierania. Kierunek odniesienia pozostaje związany z otworem. Odblask na części stałej nie gaśnie razem z ruchomą. To przybliżenie dla telefonu, bez śledzenia promieni załamujących się w szkle. W modelu sprawdzono dwa przeszklenia przesuwne od ogrodu i wschodu oraz trzy okna dachowe.
- **Koszt.** Wybór lamp zależy od widoczności i trybu. Obracanie kamery zmienia kąt widzenia w programie cieniującym bez wykonywania zrzutów obrazu. Przy zamkniętym domu działa więcej źródeł niż w 1401. Limit i brak dodatkowych map cienia ograniczają koszt, ale nie zastępują pomiaru GPU na urządzeniu.

### Kontrola na telefonie

1. W trybie Kinowym ustaw noc i zamknij dach. Od ogrodu przybliż drzwi tarasowe, otwórz je i zamknij. Światło powinno pozostać na ścianach i podłodze po odsunięciu skrzydła.
2. Przybliż okno dachowe, uchyl je i obejrzyj z boku. Po uchyleniu powinna być widoczna oświetlona powierzchnia pokoju.
3. Wybierz parter i spójrz przez zamknięte drzwi z salonu w kierunku tarasu. Wybierz też widok bez dachu i sprawdź okna na poddaszu. Z obu pokoi powinno być widać otoczenie. Powtórz z wyłączoną animacją zmiany piętra.
4. Wróć do całego domu, przełącz dzień i noc. Sprawdź również tryb Zmierzch. Oświetlenie ogrodu, widoczność otoczenia i dostępność elementów zależą od aktywnego trybu i ustawień domu.

## Kontrola techniczna

Poniższe wyniki dotyczą obliczeń na scenie Marcówek po uwzględnieniu zbioru obiektów rzeczywiście przekazywanych do rysowania. Wiersze odpowiadają kolejnym zmianom widoku. Liczby źródeł dotyczą tylko wnętrza.

| Widok | Pomieszczenia | Lampy pod przykryciem | Lampy w odsłoniętej części |
|---|---:|---:|---:|
| Cały dom | 13 | 15 | 0 |
| Parter | 7 | 1 | 7 |
| Poddasze | 6 | 0 | 7 |
| Bez dachu | 13 | 7 | 8 |
| Powrót do całego domu | 13 | 15 | 0 |

Jeden fragment parteru pozostaje zadaszony. Zdjęcie dachu nad domem nie usuwa stropu nad salonem. W 11 kolejnych obliczeniach mapa elewacji miała tę samą sumę kontrolną. Na maszynie testowej JVM pierwsze obliczenie zajęło około 125 ms, a mediana kolejnych dziesięciu wyniosła 45 ms. Pomiar wykonano w czasie kompilacji, w zakresie 14–100 ms po pierwszym uruchomieniu. Koszt ten dotyczy przygotowania sceny. Nie mierzono czasu klatki na telefonie.

Wizualizacje WebGL wykorzystują geometrię i mapę oświetlenia z kodu aplikacji oraz obliczenia dla elewacji, pokrycia i szkła. Materiały, ekspozycja i oświetlenie otoczenia w podglądzie są przybliżone. Próbę wiązania tekstury i parametrów materiału wykonano na wersji hosta Filament z backendem NOOP, po kompilacji tych samych źródeł dla hosta. To sprawdza typy i nazwy parametrów, bez rysowania klatki na Androidzie. Emulator 5570 był niedostępny. Dotyk opraw, jasność, płynność i obciążenie GPU wymagają jeszcze oceny na S25 Ultra.

Galeria obejmuje sześć ujęć z dziesięcioma obrazami i klipem ruchu pokrycia. Przełączanie, ładowanie obrazów, gotowość filmu i szerokość układu sprawdzono przy szerokościach 320, 390 i 1150 px. Film pokazuje ruch dachówek sprzed końcowej korekty materiału szyb. Osobne wizualizacje pokazują ostatnią wersję szyb.

- Gradle dla rewizji `2b897a4` uruchomił `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug` i `:app:previewVersionFile` w trybie offline z `-PpreviewVersionCode=1402`.
- Przeszły 753 testy JVM. Żaden nie zakończył się błędem. Pominięto 3 zadania generujące materiały porównawcze lub korzystające z zewnętrznych scen. Zestaw obejmuje 10 testów opraw i elewacji oraz 4 testy wnętrz i szyb. Lint zgłosił 0 błędów i 13 ostrzeżeń.

## APK do oceny

Aplikacja **BuildPlan**, pakiet `com.buildplan.preview`, wersja `0.1402.0-owner`. Sprawdzono podpisy czterech wariantów. Certyfikat ARM64 zgadza się z wersją 1401. Spośród plików w `assets/` i `lib/` zmieniły się trzy materiały Filament — `technical`, `pieces` i `translucent`. Sprawdzono zgodność ich treści ze źródłowymi plikami binarnymi, obecność nowych parametrów oraz klas w DEX. Zachowano model Marcówek, biblioteki i lokalny analizator.

- Plik `BuildApp-1402-arm64.apk`, 54 164 836 bajtów.
- SHA-256 `70f73be78d55b72e5be7ea1c6610682694c950984dd51811387923869f4c42cb`.
