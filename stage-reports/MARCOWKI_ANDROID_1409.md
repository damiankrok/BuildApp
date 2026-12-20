# BuildApp 1409 · Marcówki, morze chmur i reakcja na dotyk

Kod aplikacji `39cae724`. Wersja podglądowa na Androida, ARM64.

## Co sprawdzić w aplikacji

1. Wybierz **Kinowy** i włącz **Żywy dom**. Oddal kamerę, obróć wyspę i przejdź od widoku z góry do niskiego ujęcia. Pod wyspą powinna pozostać ciągła warstwa chmur. Obserwuj, jak bliższe obłoki przesuwają się względem skał. Automatyczny ruch może zostać wstrzymany przy ograniczeniu animacji, oszczędzaniu energii lub bezczynności.
2. Obejrzyj przód i tył wyspy. Obie strugi mają wypływać ze skały poniżej trawnika. Przytrzymaj brzeg, zmień wymiary lub kształt i zatwierdź. Po przeliczeniu działki woda powinna nadal zaczynać się w skale.
3. Porównaj dzień, zmierzch i noc. Sprawdź szczególnie, czy po oddaleniu widać różnicę między barwą elewacji, zieleni i chmur. Mgła ma w pierwszej kolejności obejmować dalekie szczyty.
4. Przesuń panel z kwotą do etapów, a potem schowaj go całkowicie. Środek białego uchwytu jest 8 dp poniżej górnej krawędzi szkła. Przy końcu zsuwania uchwyt zatrzymuje się nad paskiem systemowym, a reszta panelu znika. Pole dotyku uchwytu ma wysokość 48 dp.
5. Przytrzymaj i przesuwaj palec na panelu kwoty, etapach, logo i menu ⋮. Zbliżenie i refleks powinny podążać za palcem i łagodnie zanikać po puszczeniu. Sprawdź też krótkie i długie dotknięcie kwoty, dodanie kosztu i zmianę etapu.

## Zmiany względem 1408

| Obserwacja ze zdjęć | Co zmieniono |
| --- | --- |
| Przez pojedyncze obłoki prześwitywało niebo | Pod ruchomymi obłokami powstała nieprzezroczysta powierzchnia z reliefem i zapisem głębokości. Siatka zagęszcza się przy wyspie i rozciąga w stronę horyzontu. |
| Po oddaleniu zostawało kilka płaskich iglic | Wokół wyspy rozmieszczono 42 bryły skalne z nieregularnymi półkami i zielenią. Wokół szczytów, u podstawy wyspy i przy horyzoncie przesuwają się pasma chmur. |
| Woda spływała z obrzeża działki | Źródła są wybierane spośród wierzchołków skały na głębokości 21–48% jej wysokości. Na próbnej okrągłej działce Marcówek o średnicy około 34,4 m wypadły około 10 i 16 m poniżej trawnika. |
| Mgła rozjaśniała również dom | Próg mgły przesunięto za dom. Maksymalne krycie spadło z 59% do 26%. W trybie kinowym zmieniły się kolory nieba, kontrast, nasycenie, poświata i winieta. |
| Ciemny prostokąt przy dotknięciu | Na głównych kontrolkach wyłączono domyślną animację naciśnięcia. Android 13 i nowszy używa lokalnej soczewki AGSL o promieniu 78 dp. Starsze systemy powiększają kontrolkę względem punktu dotyku. Przy ograniczonym ruchu zmienia się tylko przezroczystość. |

## Koszt i ograniczenia

- Mapa oświetlenia i wysokości chmur jest przygotowywana poza telefonem przez `apps/android/tools/bake-clouds.py`. Plik RGBA 512 × 512 zajmuje 1 MiB. Z poziomami szczegółowości tekstura zajmuje około 1,33 MiB na GPU.
- Podłoże i szczyty mają 11 438 trójkątów i współdzielą jeden obiekt renderera. Drugi zawiera obłoki, wodę i Księżyc. Ruch zmienia parametry materiału co 50 ms bez przebudowy siatki. Obłoki nad powierzchnią korzystają z przezroczystych płaszczyzn w przestrzeni. To przybliżenie chmur objętościowych. Woda jest animowana materiałem.
- Kolory korzystają z proceduralnego nieba i mapowania tonów Filament. Nie dodano zewnętrznej panoramy HDRI ani osobnego trybu wyświetlacza HDR. Soczewka odczytuje rysowaną kontrolkę bez wykonywania zrzutów ekranu.

## Weryfikacja

- W próbie geometrycznej sprawdzono 135 scen po 18 wariantów działki. W każdej z 2430 konfiguracji oba źródła znalazły się poniżej gruntu po przeciwnych stronach. Zachowano obrys o 64 punktach, bez zdegenerowanych trójkątów. Wszystkie 102 963 sprawdzone słupki trafiły w mapę światła.
- Materiały skompilowano narzędziem Filament. W diagnostycznym renderze OpenGL na CPU sprawdzono widoki z różnych kątów oraz ciągłość ruchu przy przejściu przez 96 sekund. Maksymalna różnica na granicy pętli wyniosła 2 poziomy na 255. Próba nie odtwarza całego oświetlenia, efektów końcowych ani interfejsu urządzenia.
- Skia wykonała kod soczewki na siatce w dwóch położeniach. Poza promieniem z tolerancją jednego piksela nie zmienił się żaden piksel. Przezroczyste narożniki zachowały przezroczystość.
- Emulator `emulator-5570` był niedostępny. Wygląd na ekranie, obsługa gestów w Androidzie, wydajność GPU i zużycie energii wymagają próby na urządzeniu.
- Gradle zakończył kompilację i weryfikację powodzeniem. Spośród 804 testów JVM przeszło 801, trzy generujące materiały porównawcze pominięto. Lint zgłosił 0 błędów i 14 ostrzeżeń. Testy urządzeniowe zostały skompilowane, ale nie były uruchamiane.

## Pakiet do aktualizacji

- `BuildApp-1409-arm64.apk` ma 55 088 983 bajty. Identyfikator `com.buildplan.preview`, kod wersji `1409`, nazwa wersji `0.1409.0-owner`.
- Podpis zweryfikowano przez `apksigner`. Certyfikat jest ten sam co w 1408. Wśród 41 plików zasobów i bibliotek natywnych różnią się tylko `atmosphere.filamat`, `basin.filamat` i `clouds.rgba`. Potwierdzono obecność kodu soczewki i nowych elementów sceny w DEX.
- Pobranie pełnego pliku z serwera zwróciło HTTP 200, a żądanie zakresu bajtów HTTP 206. SHA-256 pobranego pliku i wersji lokalnej jest identyczne.
- SHA-256 APK `518dd029d26283059bccdc5445d36703013923ed86583a68d3e7720d62b4e6b2`
- SHA-256 certyfikatu `6e48fac4afaa3d70e70de5bc608aa4c4194206a9e6bc993dab56382b921ca0da`
