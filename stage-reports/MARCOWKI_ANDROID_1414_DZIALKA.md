# BuildApp 1414 · Działka o nieregularnym kształcie

## Co się zmienia

- Dom bez zapisanej działki dostaje **prostokąt** zamiast koła. Zapisana działka zostaje, jaka była.
- W edycji ogrodzenia każdy bok można **przeciąć** (najwyżej 4 cięcia na bok) i każdy odcinek osobno odsunąć albo przysunąć. Odcinki łączy prostopadły kawałek płotu.
- Koło, kwadrat i prostokąt zostają. Owal po przecięciu zamienia się w prostokąt o tych samych wymiarach, a edytor o tym mówi.

## Jak się tego używa

| Gest albo przycisk | Skutek |
| --- | --- |
| Dotknięcie płotu | Cięcie w tym miejscu |
| „Przetnij” | Cięcie wybranego odcinka możliwie blisko środka |
| Przeciągnięcie uchwytu odcinka | Odcinek dalej albo bliżej, z odległością od domu na żywo |
| Przeciągnięcie kółka cięcia | Cięcie wzdłuż boku, z długościami obu odcinków |
| „Usuń cięcie” | Dwa odcinki znowu jednym, w miejscu dłuższego |
| „Cofnij” | Krok wstecz, jedno przeciągnięcie to jeden krok |
| „Przywróć prostokąt” | Bez cięć, wymiary skrajne zostają |

Przyciski „Anuluj”, „Cofnij” i „Zastosuj” stoją poza przewijaniem. Dla TalkBack każdy odcinek i każde cięcie w panelu ma akcje: o pół metra w obie strony oraz przetnij albo usuń cięcie. Obrót telefonu nie gubi szkicu.

## Zasady kształtu

- Odcinek nie podchodzi bliżej domu niż dotąd cały bok. Odcinek przy wnęce też liczy się od skrajnej ściany, nie od wnęki.
- Najkrótszy odcinek i najwęższe przejście to 1,5 m. Uskok ma 0 albo co najmniej 0,5 m; prawie równe odcinki się wyrównują.
- Cięcie nie wejdzie w bramę ani furtkę.
- Największy zasięg boku jest taki jak dotąd: 30 m od ściany albo promień domyślnego koła, jeśli większy.
- Brama się przesuwa, gdy ma miejsce na prostym odcinku. Gdy cięcia go nie zostawiają, składa się do progu.

Zapis bez cięć ma dawną postać. Z cięciami zaczyna się od `CUT2`; starsza aplikacja pokaże wtedy swoją domyślną działkę. Błędny zapis daje prostokąt.

## Kontrakt dla wyspy

Działka z cięciami **nie musi być gwiaździsta**: odcinek wysunięty obok domu zasłania kawałek trawnika, a środek obrysu może leżeć poza działką. Pewny jest tylko środek domu `(0, 0)`. Opis jest w KDoc `Plot`.

| Funkcja | Znaczenie |
| --- | --- |
| `outline(inset)` | Wszystkie narożniki, w jednym kierunku |
| `rim(count, y)` | Zadana liczba punktów na krawędzi, z każdym narożnikiem; z tego ma wychodzić górny pierścień skały |
| `reach(0, 0, …)` | Pierwsze przecięcie, czyli część widoczna ze środka domu, zawsze pod trawnikiem |
| `under(p, w)` | Punkt krawędzi w rzędzie skały o szerokości `w` |
| `width`, `depth`, `offsetX`, `offsetZ` | Prostokąt opisany na całej działce |

W `FloatingIsland` zmieniony jest tylko sposób brania krawędzi. Nowy generator wyspy musi przy scalaniu użyć `rim` i `under` zamiast próbkowania po kącie od `offsetX/offsetZ`.

## Wydajność

- Podczas przeciągania ruszają się tylko linie na ekranie. Trawnik, płot i wyspa budują się po puszczeniu palca, poza wątkiem interfejsu; w czasie jednej budowy czeka tylko najnowszy kształt.
- Na JVM: krok przeciągania około 0,005 ms, cała działka 6–10 ms, w tym skała 3–4 ms. Na telefonie niemierzone.
- Wierzchołki i normalne płotu oraz skały liczą się teraz w tle, a nie przy wysyłaniu do karty.
- „Anuluj” wraca do poprzedniej działki bez ponownej budowy i bez fali montażu.

## Sprawdzenie

- 836 testów JVM: 833 przeszły, 3 pominięte, 0 błędów. Lint: 0 błędów, 44 ostrzeżenia. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Nowe testy losują ciągi cięć i przesunięć dla czterech domów i sprawdzają: jeden zamknięty obrys z domem w środku, zgodność `reach` z przecięciem promienia z wielokątem, zapis i odczyt, stare i błędne zapisy, słupki i przęsła bez luk poza bramą, furtką i ścianami, bramę na prostym odcinku, rośliny i psa wewnątrz płotu.
- Osobne testy sprawdzają cofanie, akcje TalkBack na poziomie szkicu oraz rozstaw uchwytów i etykiet, także przy skali tekstu 1,3.

## Czego nie sprawdzono

**Nic z tego nie było oglądane na ekranie.** Emulator był zajęty, a pierwsze uruchomienie odrzucił z braku miejsca na dysku. Nie ma zrzutów. Na scalonej wersji trzeba zobaczyć:

1. dom bez zapisu z prostokątnym płotem;
2. jedno cięcie wysunięte i jedno wsunięte, zapis i ponowne otwarcie;
3. dotknięcie płotu jako cięcie, przeciąganie uchwytów, etykiety przy brzegach ekranu;
4. panel przy czcionce 1,3 i na telefonie w poziomie, TalkBack;
5. skałę pod wysuniętym odcinkiem i we wnęce, najsłabsze miejsce tej zmiany: dotychczasowy generator był robiony pod kształty wypukłe;
6. składaną bramę i płynność przebudowy po puszczeniu palca na S25 Ultra.

## Znane braki

- Przy wielu krótkich odcinkach na niskim oknie uchwyty mogą stać bliżej niż 48 dp; wtedy łapie się najbliższy.
- Etykieta niewybranego odcinka znika, gdy nie ma na nią wolnego miejsca.
