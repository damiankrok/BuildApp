# BuildApp 1422 · Odśnieżanie dotykiem, trawnik bez pasów, kałuże za każdym razem inne

OWNER (z telefonu): pasy na trawniku wyglądają jak błąd, kałuże mają się losować, śnieg z dachu ma zależeć od grubości warstwy i więcej pylić, a dotknięcie podjazdu, ścieżki i tarasu ma je odśnieżać.

## Trawnik

Pasy były celowym śladem kosiarki. Z góry wyglądały jak usterka, więc zniknęły z trawnika, z pojedynczych źdźbeł i z trawy przy ścianach.

## Odśnieżanie (`presentation/SnowSweep.kt`)

- **Podjazd**: śnieg jedzie przed frontem od garażu do bramy i spada z krawędzi wyspy.
- **Ścieżka z płyt**: śnieg ląduje w niskich kupkach po obu stronach.
- **Taras**: tą samą falą, która podnosi deski i płyty. Obok zostaje kupka śniegu, a bryły lecą dokładnie w nią.
- Wysokość kupek zależy od grubości śniegu. Nie stają na podjeździe, przy ścianie ani za krawędzią działki.
- Miejsce zostaje czyste, dopóki nie spadnie nowy śnieg. Mocny opad zasypuje je w około półtorej minuty, stopnienie śniegu kasuje wszystko.
- Odśnieżony pas podjazdu jest nieco węższy od kostki, żeby po bokach nie wychodziła goła trawa, i kończy się na niej za bramą.
- Zwierzaki na odśnieżonej płycie stoją na płycie, nie w powietrzu.

Działa to z jednego obrazu działki widzianej z góry: kiedy front dochodzi do miejsca, czyje ono jest i jak wysoka stoi tam kupka. Odśnieżanie zmienia kilka liczb, a nie siatkę.

## Śnieg z dachu

- Ilość i wielkość brył rośnie z grubością śniegu, od pyłu przy 1 cm do ciężkiej lawiny przy 60 cm.
- Pyłu śnieżnego jest prawie trzy razy więcej i jest gęstszy.

## Jaskółka bez śniegu na oknie

Śnieg na daszku jaskółki przechodzi z tyłu, przy koszu, w śnieg na połaci, więc była to jedna bryła. Z przodu rozciągała się pionowo z daszku na połać i zasłaniała ścianę razem z oknem. `SnowGrid.part` rozcina taką bryłę wszędzie, gdzie jest uskok wyższy niż 24 cm, także przez mur bez śniegu między krawędziami. Test `noSnowHangsBeforeTheWindowOfADormer` strzela promieniami z okna na zewnątrz; ten sam pomiar na zapisanym domu z jaskółką nie znalazł śniegu przed żadnym oknem ani drzwiami.

## Kałuże

Po każdym wyschnięciu działki następny deszcz zostawia je w innych miejscach, tak samo po ponownym otwarciu aplikacji. Ilość wody zostaje taka sama. Koleiny błota zostają na swoich miejscach.
