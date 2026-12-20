# Marcówki · Android 1407

Kod aplikacji z rewizji `6a3bc71`. Kompilacja z `eecb2b8` po korekcie testu Androida. Wersja podglądowa ARM64 do aktualizacji 1406.

## Co sprawdzić w aplikacji

1. **Widoki.** W menu ⋮ są „Cały dom”, „Bez dachu” i „Parter”. „Bez dachu” zostawia obie kondygnacje. „Parter” usuwa również dach garażu. W widoku kinowym w tym samym menu jest „Pogoda i pora dnia”.
2. **Dolny pasek.** Stuknięcie kwoty otwiera statystyki. Przytrzymanie otwiera listę kosztów. Przeciągnięcie w górę wysuwa suwak etapów, a stuknięcie nazwy etapu otwiera edycję postępu. Po zwinięciu suwaka aplikacja wraca z podglądu do zapisanego stanu. Kolejne przesunięcie w dół zostawia sam uchwyt. W uchwyt można również stuknąć.
3. **Statystyki.** Sprawdź kolejno „Parter”, „Cały dom”, „Poddasze”, wybrane pomieszczenie i ponownie „Cały dom”. Przycisk powrotu do łącznych kosztów ma stałe miejsce przed przewijanymi piętrami. W wąskim oknie lub przy dużym tekście może być oznaczony ikoną domu.
4. **Budowa.** Wyłącz „Żywy dom”, zapisz etap przed położeniem pokrycia i uruchom aplikację od nowa. Wyspa ma być gotowa od początku, a model ma powstać do zapisanego etapu. Obrót ekranu nie powinien powtarzać budowy. Bez zapisanego etapu celem jest cały projekt. Aplikacja respektuje wyłączenie animacji i eksplorację dotykiem.
5. **Dach.** Przy widocznym pokryciu w trybie kinowym stuknij dach. Fala trwa około 3,15 s. Można ją wywołać z wyłączonym „Żywym domem”. Ponowne odtworzenie budowy również nie zmienia tego ustawienia.
6. **Wyspa i niebo.** W trybie kinowym włącz „Żywy dom”, oddal kamerę i spójrz na wyspę z boku. Dwie warstwy chmur przesuwają się w różnym tempie poniżej trawnika. Przy wyłączonym ruchu automatycznym pozostaje perspektywa i paralaksa podczas obrotu kamery.

## Technika i ograniczenia

- Widok parteru używa filtra usuwającego wszystkie obiekty dachu, również te przypisane do najniższego poziomu. Wybór kondygnacji w statystykach działa niezależnie od widoku modelu.
- Start budowy czeka na załadowanie geometrii oraz odczyt postępu. Przed ułożeniem harmonogramu każdy etap jest ograniczany do elementów zapisanego stanu. Puste i powtarzające się kroki są pomijane.
- Filament rysuje 14 półprzezroczystych płaszczyzn chmur i tarczę Księżyca w jednej dodatkowej partii z testem głębokości. Obiekty nie rzucają cieni. Przesunięcie chmur jest parametrem shadera zmienianym najwyżej 20 razy na sekundę. To oszczędne przybliżenie chmur przestrzennych.
- Panorama HDR ma rozdzielczość 256 × 256 na ścianę w pełnej jakości i 128 × 128 w lekkiej. Horyzont ma płynniejsze przejścia między sąsiednimi próbkami. Przy wczytywaniu domu w trybie kinowym i zmianie pogody aplikacja przygotowuje tło poza głównym wątkiem. Pamięta jedną panoramę, około 6 MiB dla pełnej jakości lub 1,5 MiB dla lekkiej w buforze CPU.
- Przy automatycznej porze dnia kierunek i oświetlona część tarczy zależą od daty, czasu i lokalizacji wybranej stacji lub domyślnego punktu aplikacji. Wzory astronomiczne są przybliżone. Księżyc jest powiększony dla czytelności, znika przy zachmurzeniu, pod horyzontem i blisko nowiu. W ręcznym ustawieniu „Noc” kierunek odpowiada stałemu oświetleniu sceny, a faza zależy od daty.

## Weryfikacja

- Bezpośrednio na pliku Marcówek (`marcowki-c-v35501.scene.json`) sprawdzono 17 etapów. Podczas każdego przebiegu kolejne zestawy obiektów rosły bez wykraczania poza docelowy zbiór, a ostatni zestaw był mu równy. Dla fundamentów wynik wyniósł 2 obiekty, dla ścian 72, dla dachu 92.
- Wykonano oddzielną kontrolę trzech filtrów sceny.

| Widok | Obiekty | Związane z dachem | Dachy przy parterze | Obiekty powyżej parteru |
| --- | ---: | ---: | ---: | ---: |
| Cały dom | 130 | 10 | 1 | 51 |
| Bez dachu | 120 | 0 | 0 | 42 |
| Parter | 78 | 0 | 0 | 0 |

- Materiał `atmosphere.mat` skompilowano narzędziem Filament `matc` dla OpenGL na Androidzie. Wersja aplikacji zawiera skompilowany materiał.
- Gradle zakończył `testDebugUnitTest`, `lintDebug`, `compileDebugAndroidTestKotlin`, `assembleDebug` i `previewVersionFile` pomyślnie. Przeszło 789 testów JVM z 792. Trzy pominięte wymagają dodatkowych danych lub generują pomoce wizualne. Lint zgłosił 0 błędów i 14 ostrzeżeń.
- Pomiar pomocniczy po kompilacji, na JVM maszyny roboczej, mediana 17 powtórzeń po rozgrzaniu. Obliczenie panoramy z chmurami i górami zajęło 35,66 ms dla 256 px oraz 9,65 ms dla 128 px. W każdej próbie 1000 odczytów z pamięci podręcznej wskazywało ten sam bufor. Te wyniki nie obejmują przesłania do GPU ani rysowania klatki na telefonie.
- Skompilowano test dotykowy `HouseStatisticsNavigationTest` przechodzący przez obie kondygnacje bez użycia systemowego przycisku Wstecz. ADB nie znalazł `emulator-5570`, a środowisko nie udostępniało KVM ani uruchomionego urządzenia. Gesty, animacje, ostateczny wygląd shadera i wydajność GPU wymagają weryfikacji na urządzeniu.

## Pakiet

- `BuildApp-1407-arm64.apk`, 54 220 101 bajtów, `com.buildplan.preview`, `0.1407.0-owner`, ARM64.
- SHA-256 pliku `6d0ed44969504350a39141f3a1dca92e521e66f598e3d7d97875ca0d48adc701`.
- Podpis zweryfikowano przez `apksigner`. Certyfikat jest ten sam co w 1406. Wśród 39 plików w `assets` i `lib` jedyną zmianą jest dodanie `atmosphere.filamat`. Scena Marcówek i lokalny analizator są zachowane.
- Pobranie w sieci środowiska roboczego zwróciło HTTP 200 i zgodną sumę SHA-256. Próba pobrania fragmentu zwróciła HTTP 206. Logowanie w przeglądarce użytkownika nie było testowane.
