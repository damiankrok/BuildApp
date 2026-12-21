# BuildApp 1412 · Modelowane chmury pod wyspą, iglice skalne i warstwowa skała

Gałąź `worktree-agent-aac1722afe1f308ec`, od `56326394` (APK 1411). Commity: `ce56b357`, `6996e17c`, `0f131337` oraz ten raport. Bez push i bez scalenia. Pakietu dla OWNER-a w tym etapie nie wydano. Scalenie z poprawką soczewki (C2) i budowę APK wykonuje koordynator.

## Prośba OWNER-a

Wszystkie chmury pod wyspą miały zniknąć: dziwne shadery, część „przyklejona do ekranu”, prześwitujące. W ich miejsce: gęste, nieprzezroczyste chmury modelowane w 3D, może mgła nad nimi, szczyty skalne wystające z chmur. Spód wyspy bardziej szczegółowy, jak na niebieskiej referencji. Dzienna kolorystyka trybu kinowego (HDR) jak na referencji. UI bez zmian.

## Co usunięto

| Element 1411 | Dlaczego wyglądał źle |
| --- | --- |
| Karty chmur w `atmosphere.mat`: 26 obłoków, 30+30 kłębów, pas 24 kart na horyzoncie, 72 sylwetki szczytów, opary przy skale, 42 mgiełki przy szczytach | Płaskie, półprzezroczyste prostokąty obracane do kamery (`getWorldFromViewMatrix`). Stąd wrażenie „przypięcia do ekranu” i prześwitywania. |
| `basin.mat` + `CloudBasin.kt` (pokład z teksturą i 42 płaskie iglice) | Płaska powierzchnia z rysunkiem chmur z tekstury. |
| `clouds.rgba` (1 MiB) i `tools/bake-clouds.py` | Tekstura potrzebna tylko kartom i pokładowi. |
| Chmury i grzbiety gór malowane w skyboksie (`CloudSea` w kubemapie, `landscape`/`clouds` w `ProceduralSky.cubemap`) | Obraz w nieskończoności, bez paralaksy. Przy obrocie kamery „jechał” razem z nią. |

Zostały: tarcza Księżyca i dwa wodospady w `atmosphere.mat`. Wodospad jest teraz wygiętą taflą 6×20 w świecie, a nie płaskim pasem. Spada do poziomu pokładu chmur.

## Co dodano

- **Morze chmur jako geometria świata** (`presentation/CloudSea.kt`, `materials/sea.mat`). Siatka biegunowa 288×136 rozciąga się do 25 rozpiętości wyspy, gęsta pod wyspą. Powierzchnia to obwiednia ok. 15 tys. kul kumulusów: kopuła, płaty na ramionach i kwiatki na szczycie. Kule łączy gładkie maksimum dwóch najwyższych, więc między kłębami powstają zaokrąglone bruzdy. Normalne liczone są z rysowanej powierzchni. W wierzchołkach zapisana jest okluzja, a zagłębienia mają niebiesko-szary kolor. Średni szczyt leży w y = 0, a rzeźba spłaszcza się ku horyzontowi. Materiał `subsurface` jest oświetlany słońcem i niebem sceny, dlatego reaguje na noc, zmierzch, pogodę i zegar. Siatka jest nieprzezroczysta i nie ma kart.
- **27 iglic skalnych z zielenią** (`materials/rock.mat`). Pierścienie warstw są gładkie dookoła i ostre na krawędziach półek. Szczelinom pionowym towarzyszy pochylenie i skręt. Na szczycie rosną drzewa, na półkach krzewy. Shader dodaje warstwowanie i spękania przypięte do skały. Iglice bliższe niż 12,5 rozpiętości są niższe od najniższego oka kamery. Dalsze tworzą wysoką linię horyzontu.
- **Mgła wysokościowa** (`FilamentModelRenderer.updatePanorama`). Leży na średnim szczycie pokładu i wypełnia doliny. Nad grzbietami chmur i u podstawy skały jest cienka. Dom zostaje czysty: mgła zaczyna się za domem i rzednie z wysokością. Kolor mgły pochodzi z tekstury skyboksu (`skyColor`), więc pokład przechodzi w horyzont bez szwu.
- **Kamera nad pokładem**. Przy widocznych chmurach renderer nie opuszcza oka niżej niż 1,55 rozpiętości nad pokładem (`CloudSea.minimumPitch`). To samo ograniczenie obowiązuje przy wskazywaniu dotykiem. Bez tego najniższa i najdalsza orbita wchodziła w iglicę. Takie ujęcie zarejestrowano na emulatorze.
- **Nowy spód wyspy** (`FloatingIsland.kt`). Odwrócony stożek ma cztery pasy klifów. Każdy kończy się wystającą półką z mchem nad podciętym nawisem. Dalej skała zwęża się w kil z „palcami”. Szczeliny i przypory są różne w każdym pasie, warstwy lekko nachylone, a obrys zaokrągla się w głąb niezależnie od kształtu działki. Pod trawnikiem jest 128 kolumn, krawędź trawnika ma nadal 64 krawędzie. Z brzegu i z półek zwisają pasma mchu i pnączy, a spod pierwszego nawisu korzenie. To osobne, zamknięte pasma w tonach MOSS, LEAF i TRUNK. Zmiana działki nadal przelicza skałę w tle. Źródła wodospadów wybierane są tylko z wierzchołków gołej skały.
- **Generowanie poza wątkiem UI**. `SeaBuffers.warm()` działa w `prepareSky` podczas ładowania. Jeśli tryb kinowy włączy się bez tego, `SeaBuffers.ready()` uruchamia wątek w tle, a wyspa przez chwilę nie ma chmur. Dzieje się tak zamiast blokowania klatki.
- **Dzienny grading** (`CinematicLook`). Balans bieli jest prawie neutralny (0,01 zamiast 0,04), więc niebo nie szarzeje. Vibrance wynosi 1,2, kontrast 1,1. Cienie są chłodniejsze, a ciepło w światłach słabsze, żeby szczyty chmur były białe. Bloom ma siłę 0,14 zamiast 0,12. Niebo tła ma głębszy błękit w zenicie i nasycony horyzont. Pod horyzontem jest jasna niebieska mgiełka zamiast szarości. Odbicie od dołu w świetle sceny jest chłodne, nie brązowe. Noc, zmierzch, pochmurna pogoda i zegar korzystają z dotychczasowych nieb.

## Liczby

| | 1411 | 1412 |
| --- | --- | --- |
| Chmury | pokład i 42 płaskie iglice: ok. 13 tys. trójkątów; ok. 209 przezroczystych kart nakładających się na dużej części ekranu, z próbkowaniem tekstury | pokład 78 048 trójkątów, 39 169 wierzchołków, jedna nieprzezroczysta warstwa, bez przezroczystości |
| Iglice | w tym samym pokładzie i kartach | 38 623 trójkąty, 27 iglic |
| Spód wyspy | ≤ 1100 trójkątów, 4 tony | 8 988 trójkątów: ok. 5 tys. skały i ok. 4 tys. pasm, 7 tonów |
| Wywołania rysowania otoczenia | 2 (pokład, karty) + 4 tony skały | 3 (pokład, iglice, woda z Księżycem) + 7 tonów skały |
| Zasoby | `clouds.rgba` 1 MiB, `basin.filamat` | `sea.filamat` 94 KB, `rock.filamat` 96 KB; tekstura usunięta |
| Generowanie (JVM na hoście, świeży proces) | — | pokład 290 ms, iglice 60 ms, w tle; na telefonie szacunkowo 0,5–1 s, nie mierzono |
| Pamięć GPU siatek | — | pokład ok. 1,25 MB wierzchołków + 0,94 MB indeksów |

Trójkątów jest ok. 9 razy więcej. Zniknęło natomiast nakładanie się kilkudziesięciu przezroczystych kart z próbkowaniem tekstury. Na mobilnym GPU koszt wypełniania był prawdopodobnie większy niż koszt wierzchołków. Tego bilansu nie zmierzono na telefonie. Ruch chmur to jedna transformacja co 50 ms zegara domu: obrót pokładu wokół osi wyspy, pełny obrót w 15 min. Geometria nie jest przebudowywana co klatkę.

**Czasu klatki nie zmierzono.** Emulator x86_64 działa bez KVM, z SwiftShader. Filament rysuje w SurfaceView, więc `gfxinfo` go nie obejmuje. Wynik z tego środowiska i tak nie przekłada się na Galaxy S25 Ultra.

## Weryfikacja

- Z 810 testów JVM przeszło 807, 3 pomocnicze pominięto, 0 błędów. Lint: 0 błędów i 44 ostrzeżenia. Ostrzeżenia to wersje zależności Gradle, ikony i jedno istniejące `AutoboxingStateCreation` w `PreviewViewModel`. Żadne nie dotyczy zmienionych plików renderera ani prezentacji. Testy urządzeniowe kompilują się. `CinematicStartupTest` tworzy atmosferę z `sea` i `rock` i nie był uruchamiany na urządzeniu.
- Nowe i zmienione testy:
  - `CloudSeaTest`: determinizm, budżet trójkątów, pokrycie pełnego koła bez dziur i fałd, jednostkowe normalne, iglice od najbliższej, ich wysokość w zasięgu kamery, `minimumPitch`, kotwica od działki, nie od kamery, okresowy dryf i wodospady z wierzchołków gołej skały.
  - `FloatingIslandTest`: obrys 64, zamknięte krawędzie, półki i nawisy, kil.
  - `GardenTest`: skybox to wyłącznie analityczne niebo, bez malowanych chmur i grzbietów.
- Na emulatorze `emulator-5570` z Androidem 10 x86_64 (TCG, SwiftShader/ANGLE), w trybie Kinowy w dzień, sprawdzono Marcówki z czterech ujęć przed zmianą i po niej. Dla dzisiejszego stanu wykonano cztery rundy porównania z referencją. Zrzuty są w scratchpadzie, nie w repozytorium:
  - przed (1411): `/tmp/claude-0/-home-user/5eccf0e3-4ef3-5405-aafb-08cd5094f39b/scratchpad/c1/before-1-default.png`, `.../c1/before-2-far.png`, `.../c1/before-3-top.png`, `.../c1/before-4-low.png`; zestawienie `.../c1/sheet-before.png`;
  - po (stan `0f131337`): `.../c1/final-1-default.png`, `.../c1/final-2-far.png`, `.../c1/final-3-top.png`, `.../c1/final-4-low.png`; zestawienie `.../c1/sheet-final.png`;
  - rundy pośrednie: `.../c1/after1-*.png`, `.../c1/after2-*.png`, `.../c1/after3-*.png`.
- Emulator często zgłaszał ANR systemu i aplikacji. W zrzucie stosu ANR aplikacji z 19:23 główny wątek czekał bezczynnie w `nativePollOnce`. Przyczyny nie można przypisać zmianom w tym etapie.

## Czego nie osiągnięto względem referencji

- Chmury to pole wysokości: kłęby nie mają podciętych boków ani nawisów. Z bardzo niskiej kamery widać więc „wydmy”, a nie piętrzące się cumulusy. Brakuje prawdziwego rozpraszania wolumetrycznego, prześwietlonych brzegów pod słońce i miękkiej poświaty z referencji.
- Chmury nie przesłaniają skały częściowo. Ani skały wyspy, ani iglic nie owijają smugi mgły, a w referencji mgła spowija dół skał. Jest tylko mgła wysokościowa.
- Iglice i spód wyspy pozostają niskopoligonowe, w stylu reszty sceny: korony drzew to kule. Nie mają roślinności wiszącej po bokach na całej wysokości ani tekstur skał.
- Szczyty wysokie i bliskie, jak na pierwszym planie referencji, kolidowały z kamerą. Iglice w zasięgu kamery są więc najwyżej ok. 1,3 rozpiętości nad pokładem.
- Kolor oceniono tylko na emulatorze z AgX. Niebo przy horyzoncie wypada nieco szarawo-lawendowe, a referencja ma czystszy błękit. Nocy, zmierzchu i śniegu z nowymi chmurami nie sprawdzono wzrokowo. Sprawdzono tylko kod i testy, które wybierają ich niebo i światło.

## Ryzyka

- Ograniczenie kamery działa w rendererze, nie w `OrbitCamera`. Przy najniższych i najdalszych ujęciach gest pionowy ma „martwą strefę”: palec przesuwa się dalej, obraz nie. Nakładki UI rzutujące punkty z pozy modelu mogą w tym ujęciu przesunąć się względem obrazu. Edycja działki jest wysoko, więc jej to nie dotyczy.
- Liczba trójkątów rośnie z ok. 14 tys. do ok. 126 tys. Na S25 Ultra powinno to być tanie, ale tego nie zmierzono. Jeśli pojawi się zacinanie, najpierw należy zmniejszyć `CloudSea.SECTORS`/`RINGS` i liczbę drzew na iglicach.
- Na słabym telefonie generowanie trwa ok. 0,5–1 s w tle przy ładowaniu. Przy przełączeniu na tryb kinowy bez ładowania chmury pojawiają się z opóźnieniem.
- Przy mgle `skyColor` z kubemapy skyboksu i `fogColorFromIbl` sprawdzono w Filament 1.75.1 tylko wygląd na emulatorze. Kod natywny ani wersja Filamenta się nie zmieniły, więc kontrole `.so` nie były potrzebne.
- Zmieniono 3 linie w `ui/PreviewViewModel.kt`: rozgrzewanie `SeaBuffers.warm()` zamiast usuniętych `CloudBasin` i `CloudLookup`. To nie jest UI Compose, ale plik leży w `ui/`. Przy scalaniu z C2 możliwy jest drobny konflikt.

## Na telefonie sprawdzić

1. Tryb Kinowy w dzień: oddalenie, obrót, widok z góry i nisko. Chmury powinny być nieruchome względem świata. Prześwitów nie powinno być.
2. Zmierzch, noc i pogoda śnieżna. Chmury powinny ciemnieć razem z niebem.
3. Płynność przy pełnym oddaleniu i przy domu, z włączonym „Żywym domem” i bez niego.
4. Zmiana kształtu działki. Skała ma się przeliczyć, wodospady mają nadal wypływać ze skały, a iglice nie mogą wchodzić w wyspę.
