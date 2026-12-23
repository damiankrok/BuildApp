# BuildApp 1418 · Ziemia, trawa i błoto

Trawnik jest trawnikiem, a nie zielonym kolorem. Goła ziemia ma grudki, kamyki i ślady kół. W deszczu ziemia robi się błotem, a nie suchą ziemią z plamami wody.

## Co widać

| Miejsce | Teraz |
| --- | --- |
| Trawnik z daleka | plamy bledszej i ciemniejszej trawy, ledwo widoczne pasy po kosiarce, kępy koniczyny |
| Trawnik z bliska | prawdziwe źdźbła wokół oka, ruszane wiatrem; im dalej, tym niższe, aż znikają |
| Pod słońce | trawa świeci żółtawo; ze słońcem za plecami jest pełna i równa |
| Przy murze, płocie, kostce, drzewach i na brzegu | trawa dłuższa, niedokoszona |
| Przy furtce, ścieżce i podjeździe | trochę wydeptana, prześwituje ziemia; tam, gdzie biega pies, tylko cieńsza |
| Brzeg działki | gęste kępki zamiast gładkiego zielonego wałka |
| Budowa | ubite, jasne miejsca i luźna, ciemna ziemia; koleiny na podjeździe i wokół domu, odciski butów, żłobki po wodzie; bez bruzd |

| Deszcz | Goła ziemia |
| --- | --- |
| pierwsze sekundy | ciemnieje |
| do ok. 1,5 min w ulewie, ok. 3 min w zwykłym deszczu | mięknie od zagłębień w górę, błyszczy, koleiny i kałuże napełniają się brązową wodą |
| mżawka | tylko lepka ziemia, bez kałuż |
| po deszczu | schnie ok. 5 minut: najpierw wypukłości, na końcu koleiny |

- Na trawie deszcz daje ciemniejszą zieleń i krople na źdźbłach. Woda stoi tylko w zagłębieniach, z trawą w środku.
- Gdy deszcz padał już przed otwarciem domu, błoto jest od razu. Tak samo przy wyłączonych animacjach.
- Błoto i mokra trawa są tylko w wyglądzie Kinowym, jak reszta pogody. Nowa trawa i ziemia także w Realistycznym i Szczegółowym. Przytulny, Zmierzch i Baśniowy mają swój kolor z rysunkiem trawy. Model, Makieta, Kreska i techniczne bez zmian.

## Jak to działa

- `GroundTextures`: dwa obrazki malowane w kodzie z tysięcy pojedynczych źdźbeł, grudek i kamyków.
- `GroundMap`: jeden obrazek na działkę: gdzie wydeptane, gdzie kosiarka nie sięga, gdzie w ogóle rośnie trawa, gdzie koleiny. Korzysta tylko z funkcji `Plot`, więc działa z każdym kształtem.
- `soil.mat` rysuje ziemię i, skompilowany drugi raz, trawnik. `blades.mat` rysuje źdźbła.
- `Mud`: ile deszczu wsiąkło. Zapisuje parametry najwyżej kilka razy na sekundę, w spoczynku wcale.

## Liczby

| | Było | Jest |
| --- | --- | --- |
| Trawnik z brzegiem | 5,3 tys. trójkątów | 8,8 tys. |
| Goła ziemia budowy | 6,2 tys. | 8,1 tys. |
| Niedokoszona trawa | – | 31–38 tys. trójkątów, 2,8 MB; rysowana bliżej niż 34 m |
| Trawa przy roślinach | – | 2,3 tys. |
| Źdźbła przy oku | – | 3000 kopii jednej kępki, 81 tys. trójkątów, 1,4 KB; rysowane bliżej niż 9 m |
| Obrazki na karcie | 1,4 MB | 5,1 MB: dwa po 1,4 MB i 1 MB na działkę więcej |
| Materiały | `soil` 112 KB | `soil` 132, `lawn` 129, `blades` 107, `fringe` 104 KB |
| Rysowań | 1 | 1, z bliska do 4 |

Przygotowanie w tle, JVM na obciążonej maszynie: obrazki 0,5 s (raz, w czasie wczytywania domu), mapa działki 0,1 s, za pierwszym razem 0,5 s, trawa ok. 0,02 s.

## Sprawdzenie

SPRAWDZENIE_TU
- Obraz oceniany w podglądzie Filamenta na komputerze: z bliska, średnio i z daleka, sucho, lekki deszcz, ulewa, schnięcie, zmierzch, noc, śnieg 2 i 5 cm, wyglądy Realistyczny, Baśniowy i Przytulny, dwa domy, działka z cięciami. Poprawiany w kilku rundach: trawa wyglądała najpierw jak mech, a błoto jak mokry beton.
- Zdjęcia przed i po: katalog `edit1418/ground` w scratchpadzie, poza repozytorium.

## Czego nie sprawdzono

- **W aplikacji nikt tego jeszcze nie widział.** Nie mierzono czasu klatki. Najdroższe miejsce to zbliżenie na trawnik i na mokrą ziemię.
- Shadery w wersji na telefon są skompilowane, ale nie rysowane. Źdźbła czytają obrazek w shaderze wierzchołków, czego aplikacja dotąd nie robiła.
- Czy przy obracaniu domu trawa nie migocze, oceniano tylko na nieruchomych obrazach.

## Czego brakuje

- W nocy trawa z dala od lamp jest prawie czarna, tak jak przedtem.
- Koleiny i odciski to rysunek światła, nie wgłębienia: patrząc całkiem z boku, ziemia jest płaska.
- Przy 5 cm śniegu na brzegu działki nadal widać pas zielonej darni.
- Donic i rabat z ziemią nie ma jako osobnych miejsc, więc nie dostały nowej ziemi.
