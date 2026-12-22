# BuildApp 1415 · Edytor ogrodu

## Co się zmienia

- **Przytrzymanie trawnika** (albo rośliny) otwiera edycję ogrodu, tak jak przytrzymanie płotu otwiera edycję działki. Kamera płynnie pokazuje całą działkę, a po wyjściu wraca.
- Na trawniku stoi teraz **18 rodzajów roślin i ozdób** z liści, płatków i gałązek zamiast gładkich kul i stożków: drzewo liściaste, brzoza, świerk, jabłoń z owocami, wiśnia w kwiatach, klon palmowy, krzew, hortensja, róża, lawenda, trawy, rabata, słoneczniki, żywopłot, muchomory, głaz z mchem, ławka i poidło z ptakiem. Każdy rodzaj ma trzy odmiany (ławka jedną).
- Ogród jest osobną warstwą. Zmiana rośliny nie przebudowuje trawnika, płotu ani wyspy.

## Jak się tego używa

| Gest albo przycisk | Skutek |
| --- | --- |
| Przytrzymanie trawnika | Wejście do ogrodu; na roślinie od razu ją wybiera |
| Przeciągnięcie rośliny | Roślina unosi się i idzie za palcem |
| Puszczenie na domu, tarasie, podjeździe, ścieżce, przy furtce albo za płotem | Roślina i jej pierścień czerwienieją, panel mówi „Tu nie może stać”, po puszczeniu wraca na najbliższe wolne miejsce |
| Przeciągnięcie na panel | Usuwa |
| Dotknięcie rośliny | Rozmiar (60–150%), obrót, powielenie, usunięcie |
| Dotknięcie obrazka w palecie | Roślina sama znajduje miejsce w widocznej części ogrodu |
| Wyciągnięcie obrazka w górę albo przytrzymanie | Niesie roślinę na wybrane miejsce |
| Palec na pustym trawniku, dwa palce | Kamera, jak zwykle |

„Anuluj”, „Cofnij” i „Zapisz” są zawsze widoczne. „Przywróć domyślny” też można cofnąć. Limit to 80 roślin na działkę, z komunikatem. Dla TalkBack: wejście do ogrodu jako akcja widoku domu, sadzenie z palety, następna i poprzednia roślina oraz przesunięcie o pół metra w cztery strony.

## Domyślny ogród: jedna decyzja do potwierdzenia

Bez zapisu stoją **te same rośliny w tych samych miejscach i rozmiarach**, co dotąd. Rysuje je jednak nowy model, więc wyglądają lepiej niż w 1414. Zostawienie starych kul dałoby w jednym ogrodzie dwa style albo podmianę wyglądu w chwili wejścia do edytora.

## Zapis

- Osobno dla każdego domu, klucz `garden1.<dom>`, postać `OGROD1|rodzaj,x,z,rozmiar,obrót,numer|…` w metrach od środka domu.
- Błędny zapis daje domyślny ogród. Rodzaj nieznany starszej aplikacji jest pomijany, reszta zostaje. Pusty ogród to też wybór.
- Zapisany domyślny ogród kasuje klucz, więc dalej dopasowuje się do działki.
- Po zmniejszeniu działki rośliny spoza płotu stają w najbliższym wolnym miejscu, ale zapis się nie zmienia: po powrocie do większej działki wszystko stoi tam, gdzie było.

## Zasady i wydajność

- Wolne miejsce liczone jest z trójkątów domu, nie z prostokątów, więc wnęka jest trawnikiem. Drzewo trzyma się od ściany na trzy czwarte korony.
- Pies omija posadzone rośliny. Światła pod drzewami przechodzą po zapisie do nowych drzew.
- Jedno rysowanie na roślinę, wspólne siatki dla rodzaju i odmiany, jedna instancja materiału. Wiatr liczy karta graficzna, śnieg to jeden parametr. W spoczynku nic nie pracuje.
- Roślina ma 0,5–3,9 tys. trójkątów, średnio ok. 2,3 tys.; 60 mieszanych roślin to ok. 145 tys. Wszystkie siatki razem zajmują do 7 MB.
- Na JVM: wszystkie modele ok. 40 ms w tle, sprawdzenie miejsca ok. 1 µs, najbliższe wolne miejsce ok. 1 ms, dopasowanie 80 roślin do innej działki ok. 45 ms w tle. Na telefonie niemierzone.

## Sprawdzenie

- Po scaleniu z `main` (nowy świat wyspy i statystyki): 877 testów JVM, 0 błędów, 3 pominięte. Lint: 0 błędów, 44 ostrzeżenia. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Nowe testy: zapis i odczyt, błędne zapisy, wolne miejsca dla pięciu domów na działce prostokątnej, okrągłej i z cięciami, zmniejszenie działki, limit, cofanie po 250 losowych działaniach, trafianie palcem, ruch rośliny aż do bezruchu, pies omijający drzewa, budowa i koszt każdego modelu.
- Rośliny, śnieg i kolory obejrzane w podglądzie Filamenta na komputerze, z prawdziwym materiałem `plants` i światłem trybu kinowego.

## Czego nie sprawdzono

**Aplikacji z edytorem nikt jeszcze nie widział na ekranie**, bo emulator był zajęty. Niesprawdzone: gesty, panel (także przy czcionce 1,3 i w poziomie), pierścienie, unoszenie i lądowanie rośliny, TalkBack oraz płynność na S25 Ultra. Shadery w wersji mobilnej zostały tylko skompilowane.

## Znane braki

- Nie ma widocznego przycisku wejścia do ogrodu; edytor działki też go nie ma. Jest przytrzymanie i akcja TalkBack.
- Na ekranie telefonu cała działka jest szeroka, więc małe kwiaty mają kilka milimetrów. Pomaga powiększenie dwoma palcami.
- Przy przeciąganiu do brzegu ekranu kamera nie przesuwa się sama.
- Gest zaczęty na roślinie należy do rośliny, także gdy ktoś chciał obrócić dom.
- Rośliny nie nachodzą na siebie pniami, ale koronami mogą.
