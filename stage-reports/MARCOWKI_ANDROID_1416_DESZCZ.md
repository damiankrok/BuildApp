# BuildApp 1416 · Deszcz moczy, dach wyrzuca śnieg i wodę

Fala dachówek wyrzuca z dachu to, co na nim leży: śnieg albo wodę. W deszczu wszystko na dworze robi się mokre, a na ziemi stają kałuże. Dane o pogodzie i samą warstwę śniegu opisują osobne części 1416.

## Co widać

| Pogoda | Fala dachówek |
| --- | --- |
| Leży śnieg | bryły, płyty i okruchy lecą w górę, spadają na połać, zjeżdżają i przelatują przez okap; za nimi pył w słońcu, a przy ziemi małe obłoki |
| Pada deszcz | krople z grzbietu fali i z okapu, nisko nad dachówkami rzadka mgiełka |
| Sucho | nic |

- Dotknięcie dachu wyrzuca dużo. Fala, którą dom puszcza sam, tylko trochę pyłu i kilka małych brył, tak samo jak łagodniej narusza samą warstwę.
- Im grubszy śnieg, tym więcej i większych brył. Cienka warstwa daje prawie sam pył.
- Bryły ruszają z tej samej fali, która podrzuca dachówki i łamie śnieg, z wierzchu śniegu, a nie spod niego.
- Kilka dotknięć pod rząd to kilka osobnych wyrzutów, najwyżej pięć naraz.

| W deszczu | |
| --- | --- |
| Dach, blacha, komin | wyraźny połysk, każda dachówka trochę inny |
| Podjazd, taras, ścieżka, płot, brama, ramy okien | ciemniejsze i gładsze |
| Elewacja | tylko lekko ciemniejsza |
| Trawa, liście, skała wyspy | delikatny połysk |
| Kałuże | na trawniku, podjeździe, kostce tarasu i na gołej ziemi budowy; odbija się w nich niebo i bryła domu, od kropel rozchodzą się kręgi |

- Moczenie trwa ok. 3 s, schnięcie ok. 8 s. Kałuże pojawiają się po zmoknięciu i kurczą się do najgłębszych miejsc.
- Wnętrza są suche, także po zdjęciu dachu.
- Tam, gdzie leży śnieg, nic nie świeci i kałuż nie ma.
- Kręgi stoją, gdy dom odpoczywa. Przy wyłączonych animacjach nie ma kręgów ani wyrzutów, a zmiana jest od razu.
- Wszystko tylko w wyglądzie Kinowym.

## Jak to działa

- `RoofBurst`: dla każdego kawałka raz liczona jest cała droga: dachówka, chwila przejścia fali, lot, lądowanie na połaci, zjazd, okap, ziemia albo to, co stoi pod okapem. Karta graficzna dostaje jeden zegar na falę. Bez nazw domów i współrzędnych.
- `BurstWaves`: pilnuje, która fala wyrzuca i od kiedy. Dach ukryty, w budowie, dom w izolacji albo inny wygląd: nic.
- `PuddleMap`: jeden obrazek 256 × 256 na działkę. Mówi, gdzie ziemia jest niżej i jak wysoki jest dom, żeby kałuża mogła go odbić bez drugiego rysowania sceny. Poziom wody jest dobierany do powierzchni, więc udział kałuż nie zależy od wielkości działki.
- `WetSurfaces`: kilka parametrów istniejących materiałów, zapisywanych tylko podczas moknięcia i schnięcia. Kręgi idą za zegarem domu.
- W deszczu odbicia biorą jaśniejsze, pochmurne niebo. Niebo za domem się nie zmieniło.
- Lecące kawałki nie odpowiadają na dotyk.

## Liczby

| | |
| --- | --- |
| Najsilniejsza fala, główny dom | 600 brył, 1500 okruchów, 60 obłoków pyłu; 35 tys. trójkątów, 2 rysowania |
| Fala w deszczu, główny dom | 960 kropel i obłoków łącznie, 2 tys. trójkątów, 1 rysowanie |
| Czas do ostatniego pyłu | 6,4 s od początku fali |
| Przygotowanie na JVM | wyrzut 0,2–0,7 s, mapa kałuż 0,1–0,45 s; w tle, przy pierwszym śniegu lub deszczu |
| Kałuże w pełnym deszczu | 7,7% wolnej ziemi na głównym domu; test pilnuje 6–12% na pięciu domach, na działce prostokątnej i okrągłej |
| Materiały | dwa nowe po ok. 35 KB; `technical`, `pieces`, `garden` większe o ok. 14 KB, `soil` o ok. 9 KB |

W spoczynku nic z tego się nie rysuje poza kałużami, które są częścią trawnika.

## Sprawdzenie

- Po scaleniu z `main` (śnieg, góry, suwak): 994 testy JVM, 0 błędów, 4 pominięte. Lint: 0 błędów, 44 ostrzeżenia, tyle samo co dotąd. Testy urządzeniowe się kompilują, nie były uruchamiane. Potem zmieniła się tylko kolejność zwalniania jednej tekstury; kod się kompiluje.
- 18 nowych testów: kawałki startują na połaci i w chwili fali, nic nie jest NaN, prawie wszystkie kończą na dachu albo niżej, żaden nie skacze, limity, ilość rośnie ze śniegiem i deszczem, nic z suchego ani ukrytego dachu, pięć fal to pięć wyrzutów, czas moknięcia, udział kałuż i ich odstęp od ścian, wnętrza suche.
- Wygląd oglądany w podglądzie Filamenta na komputerze, z tym samym kodem geometrii i tymi samymi materiałami, razem z nową warstwą śniegu: główny dom i jeden dom z koszem dachu. Poprawiany w kilku rundach. Bryły wyglądały najpierw jak kamienie, pył jak marmur, kałuże jak łaty w moro, a mgiełka jak dym.
- Zdjęcia: katalog `rain1416` w scratchpadzie, poza repozytorium.

## Czego nie sprawdzono

- **W aplikacji nikt tego jeszcze nie widział.** Kod rysujący tylko się kompiluje: start wyrzutu po dotknięciu, pięć fal naraz, moknięcie w ruchu i kręgi nie były uruchamiane.
- Shadery w wersji na telefon są skompilowane, ale nie rysowane.
- Czasu klatki na telefonie nie mierzono. Najdroższe miejsca to zbliżenie na dużą kałużę i pył blisko kamery.

## Czego brakuje

- W kałuży odbija się dom, ale nie drzewa, płot ani lampy. Kolor odbicia jest szary i uproszczony.
- W dzień kałuża na jasnym, mokrym podjeździe słabo się odcina.
- W nocy połysk dachu jest ledwo widoczny, bo lampy domu nie świecą na mokre dachówki.
- Duży obłok pyłu może mieć prostą krawędź tam, gdzie wchodzi w ścianę.
- Kawałek, który trafi w lukarnę albo komin, znika w miejscu zderzenia. Na dachu z wieloma lukarnami to ok. 2–3%.
- Bryły nie zostają na śniegu pod okapem i nie rzucają cienia.
- Mury w budowie nie mokną.
