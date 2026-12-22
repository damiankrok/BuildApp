# BuildApp 1414 · Statystyki kosztów: jeden panel z kwoty, wybór dotykiem domu

Gałąź `worktree-agent-a013065def2f5d4ae`, od `a5e2b731` (APK 1413). Bez push, scalenia i pakietu dla OWNER-a.

## Prośba OWNER-a

Wejście w statystyki nie może zmieniać wyglądu domu, najwyżej kamera może się przemieścić. Panel ma wyrastać z kwoty. Górny pasek ma zniknąć, zostaje tylko koło na podłodze. Pomieszczenia nie wybiera się z listy, tylko dotykiem podłogi, a ściana oznacza całe piętro. Zamiast zakładek „dom, parter, poddasze” u góry ma być coś w dolnym panelu. Podwórko ma być osobną kategorią.

## Wygląd zostaje

| Co zmieniało wygląd | Teraz |
| --- | --- |
| `Viewport.kt`: `setScenery(!model.statisticsOpen, …)` zdejmowało wyspę, ogród, ogrodzenie, ludzi i chmury | Otoczenie rysowane bez zmian |
| `HouseWorkspace.kt`: warstwa deszczu i śniegu tylko poza statystykami | Zostaje |
| Statystyki trzymały własną kopię stanu widoku: cały projekt zamiast oglądanego etapu, warstwa „wszystko” | Widok wynika na bieżąco ze stanu wybranego przez OWNER-a: wygląd, pogoda, zegar i etap budowy |
| Odsłonięte piętro liczyło się w rendererze jak budowa: gasły lampy, znikał ogród i ozdoby sezonowe | Nowe pole `ViewerState.cutaway`: zdjęty dach nie jest budową |
| Zegar domu stawał, a dym i chmury zwalniały do ok. 8 klatek na sekundę | Rytm jak na ekranie głównym; stoi tylko obrót i kołysanie kamery |
| Przy poddaszu parter znikał, więc piętro wisiało nad trawą | Zdejmowane jest tylko to, co nad piętrem; dom pod nim stoi |

**Odsłanianie piętra** (`StoreyExposure`): elementy unoszą się i znikają od najwyższych, wracają od najniższych, razem 850 ms. Dachówka odlatuje i wraca falą, jak dotąd. Zmiana decyzji w połowie zawraca każdy element z miejsca, w którym jest. Bez rozbłysku.

**Jeden lot kamery.** Dotąd kamera, ramka obrazu i pomiar panelu ruszały się osobno, a po zmierzeniu panelu lot był celowany drugi raz. Teraz miejsce panelu wynika z rozmiaru okna, zanim panel powstanie. Kamera i ramka jadą na jednym zegarze i z jednym wygładzeniem. Powrót zaczyna się razem ze składaniem panelu, nie po nim.

## Panel

- Górnego paska, wyboru Model/Koło/Lista, listy pomieszczeń, okna wyboru miejsca i strzałek „następny pokój” nie ma. Zapis `statistics.layout` jest kasowany.
- Szkło kwoty samo jedzie do prostokąta panelu i z powrotem. Liczba przemieszcza się na miejsce sumy, treść mierzona jest raz. Sprężyna jest tłumiona krytycznie.
- Ścieżka „Cały dom › Parter › Salon”: każdy rodzic jest drogą powrotu.
- **Mały przekrój domu** zamiast zakładek: piętra jedno na drugim pod dachem, obok pas podwórka z drzewem. Świeci to, co jest liczone. Dotknięcie wybiera, ponowne wraca do całości. TalkBack czyta nazwę i kwotę, a pokoje otwartego piętra ma jako akcje.
- Podział według kategorii, etapów, miejsc i rodzajów, wpisy oraz „+” dla bieżącego miejsca zostały.
- Sumy liczone są z wyprzedzeniem poza wątkiem interfejsu (`CostsViewModel.statistics`), więc panel ma liczby od pierwszej klatki, bez kółka ładowania.

## Dotyk

| Gdzie jesteś | Dotknięcie | Wynik |
| --- | --- | --- |
| Cały dom, podwórko | ściana, okno, dach | piętro tego elementu |
| | trawnik, ogrodzenie, brama, lampa ogrodowa | Podwórko |
| Piętro, pokój | podłoga pokoju | pokój |
| | ściana | całe piętro |
| | trawnik | Podwórko |
| Wszędzie | sektor koła | wpisy tego sektora |
| | niebo, chmury | nic |

Dotknięte miejsce rozbłyskuje na ok. 0,6 s. Przeciąganie obraca, szczypanie przybliża.

## Podwórko

Koszty „na zewnątrz” mają własną sumę, podział i koło na trawniku. Wchodzą też do sumy całego domu, a pod sumą stoi „W tym podwórko …”. Dodanie kosztu z podwórka ustawia je od razu jako miejsce. Nazwa `costs_target_outside` zmieniona z „Na zewnątrz” na „Podwórko” w całej aplikacji. Zapisane dane się nie zmieniają.

## Koło

Przy zmianie miejsca koło przesuwa się po ziemi, a sektory zmieniają kąt i szerokość. Podpisy stoją obok koła, poniżej podstawy domu i nad panelem; sektory poniżej 3 % mają tylko wiersz w panelu. Koło mieści się między domem a ogrodzeniem. Gdy nic się nie rusza, rysunek nie jest odświeżany.

## Sprawdzenie

- 828 testów JVM: 825 przeszło, 3 pominięte, 0 błędów. Lint: 0 błędów, 44 ostrzeżenia, tyle samo co w 1413. Testy urządzeniowe się kompilują, nie były uruchamiane; `HouseStatisticsNavigationTest` opisuje nowy przebieg.
- Test liczy rzut kamery dla każdego miejsca (cały dom, podwórko, piętra, pokoje) na trzech rozdzielczościach i dwóch wielkościach pisma: całe koło leży nad panelem.
- **Emulator (Android 10, wygląd Linie), na wersji sprzed ostatnich poprawek:** dotknięcie kwoty otwiera panel, górne przyciski znikają, wygląd Linie zostaje podczas lotu kamery, dotknięcie dachu otwiera Poddasze, ścieżka, przekrój, suma i koło przechodzą na nowe miejsce.
- Na emulatorze wykryto i poprawiono, ale już nie obejrzano ponownie: panel zajmował ponad pół okna i ucinał koło; podpisy największych sektorów wypadały, a zostawały małe; komin i rama szczytu zasłaniały pokoje poddasza, przez co dotknięcie podłogi otwierało parter.

**Niesprawdzone na ekranie:** tryb Kinowy, pokój po dotknięciu podłogi, podwórko, powrót ścieżką, zamknięcie, światła nocą, panel w poziomie, TalkBack. Emulator zakończył pracę w trakcie prób (zawieszony wątek procesora).

## Ryzyko i braki

- Płynności nie zmierzono. Na emulatorze klatka trwa sekundy, a okno się zawiesza (`reserveNext failed`), tak jak w 1412 i 1413.
- Po wyjściu do pulpitu i powrocie (jedyny sposób na odwieszenie okna) obraz 3D był na emulatorze pusty, także na ekranie głównym, poza statystykami. Nie ustalono, czy to emulator, czy błąd wznawiania widoku. Na telefonie trzeba wyjść z aplikacji i wrócić.
- Koło jest rysowane nad obrazem 3D, więc nie zasłaniają go drzewa ani samochód stojące na trawniku.
- W wyglądach rysunkowych (np. Linie) nie ma trawnika. Dotknięcie pustego miejsca obok domu w granicach działki też oznacza Podwórko.
- Granica działki pochodzi z `Plot.reach`. Nieregularna działka z równoległego etapu musi utrzymać tę funkcję.
