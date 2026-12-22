# BuildApp 1417 · Działka i wyspa jako jedna bryła

Brzeg działki przechodzi teraz w skałę: trawnik wychodzi kawałek za płot, zawija się nierówną darnią, pod nią jest ziemia z korzeniami, a niżej kamień. Prosta brązowa listwa i ciemne szpary zniknęły.

## Co widać

| Miejsce | Teraz |
| --- | --- |
| Za płotem | 0,2–0,95 m trawy, raz szerzej, raz węziej; płot, brama, furtka i rośliny stoją tam, gdzie stały |
| Krawędź | darń zwisa 11–45 cm, z kępkami trawy; tu i ówdzie głaz |
| Pod darnią | pas ziemi z korzeniami i kamykami, od zera do ok. 0,75 m; znika tam, gdzie skała dochodzi do trawy |
| Skała | wystaje tak daleko jak darń, dookoła całej działki, także we wcięciach |
| Budowa | ten sam brzeg z gołej, kruszącej się ziemi |
| Śnieg | przykrywa brzeg i zwisa nad nim |
| Deszcz, noc | mokra darń; kałuże dalej tylko w środku; światło lamp płotu sięga brzegu |

Podjazd i ścieżka kończą się jak dotąd na linii płotu, dalej jest trawa.

## Jak to działa

- `Brow` liczy linię brzegu z odległości od obrysu działki. Korzystają z niej trawnik (`Scenery`), budowa (`BuildSite`), skała (`FloatingIsland`) i śnieg (`SnowCover`).
- `BrowEarth` dokłada ziemię, korzenie i głazy do siatki skały. Nie ma nowego rysowania ani nowego materiału.
- Ziemia zaczyna się wewnątrz darni, a kończy wewnątrz kamienia. Miejsce szukane jest w gotowej skale, więc szpara nie powstaje przy żadnym kształcie.
- Stropy jaskiń z wodospadami są grubsze i nieco niżej. W starej skale bywały dziurawe; zasłaniała je dawna płyta.
- `world.bin` i dalekie wyspy są bez zmian; pilnuje tego istniejący test.

## Liczby

| | Było | Jest |
| --- | --- | --- |
| Trawnik | 24 trójkąty | 5,3 tys. |
| Skała z ziemią (główny dom) | 62,9 tys. | 65,9 tys. |
| Razem | | +8,3 tys. |
| Goła ziemia na budowie | 4,2 tys. | 6,2 tys. |
| Skała, JVM po rozgrzaniu | 120–140 ms | 119–199 ms |
| Cała działka, JVM | 20–44 ms | 24–49 ms |

Pomiar czasu był na obciążonej maszynie. Wszystko liczy się w tle, nic co klatkę.

## Sprawdzenie

- 997 testów JVM, 0 błędów, 4 pominięte. Lint: 0 błędów, 44 ostrzeżenia, tyle samo co w 1416. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Nowe testy (`BrowTest`): równy grunt pod całą linią płotu, brak prostej krawędzi, początek ziemi w darni i koniec w kamieniu na każdym odcinku, kamień pod całym trawnikiem i nigdy nad nim, limit trójkątów, ten sam brzeg na budowie, powtarzalność. Osiem kształtów działki; w stałych testach pięć domów, raz ręcznie dwanaście.
- Zmienione oczekiwania istniejących testów, bo zmieniła się geometria: spód trawnika nie sięga już 55 cm; źdźbła i głazy za płotem mogą wystawać nad trawę; śnieg kończy się na brzegu, nie na płocie; równe trójkąty sprawdzane są na samej skale, bez ukrytego końca ziemi.
- Obraz oceniany w podglądzie Filamenta na komputerze, z tymi samymi siatkami i materiałami: oba widoki ze zdjęć, wygląd realistyczny i kinowy, śnieg 3 i 20 cm, noc, deszcz, budowa, działka z cięciami, koło, najmniejsza działka, drugi dom, wodospady.
- Zdjęcia przed i po: katalog `brzeg1417` w scratchpadzie, poza repozytorium.

## Czego nie sprawdzono

- **W aplikacji nikt tego jeszcze nie widział**, ani na emulatorze, ani na telefonie. Płynności i czasu na telefonie nie mierzono.
- Wąskiego wcięcia (1,5 m) nie oglądano ani nie ma go wprost w nowych testach; może zarosnąć darnią z obu stron.
- Podgląd nie rysuje otwartego wykopu z nowym brzegiem; sprawdzają go tylko testy.
- Model, Makieta i Kreska nie pokazują trawnika ani wyspy gotowego domu. Ich widoku budowy nie oglądano, podobnie jak wyglądów Przytulny, Zmierzch i Baśniowy.

## Czego brakuje

- Trawa jest nadal jednolitym kolorem wyglądu, więc z bliska zawinięcie wydaje się gładkie. Rysunek trawy to osobna zmiana materiału.
- Głaz bieleje w śniegu, ale nie ma własnej czapy.
- Przy zmianie działki stara skała stoi, aż nowa będzie gotowa; przez tę chwilę widać pod darnią płaski spód ziemi.
- Na najmniejszej działce taras wystaje za brzeg, tak jak wcześniej.
