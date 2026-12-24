# BuildApp 1421 · Gizmo 3D, ściany pod kątem, dźwięk w przestrzeni

OWNER (z telefonu): ściany tylko prosto lub równolegle, dachu nie dało się zaznaczyć i podnieść, uchwyty przelatywały po ekranie i się obracały, dźwięki muru i dachówek były nieładne, ptaki nie brzmiały bliżej i dalej, a taras nie reagował na dotyk jak dach.

## Dlaczego uchwyty latały

Każda klatka rozsuwała je od nowa, żeby na siebie nie zachodziły. Przy obrocie kamery odpychały się więc w inne strony. To rozsuwanie zostało usunięte w edycji domu i działki.

## Gizmo w środku elementu

- Trzy narzędzia w panelu: **Przesuń**, **Skaluj**, **Obróć**. Czego elementowi nie da się zrobić, jest wyszarzone.
- Bryły 3D wzdłuż prawdziwych linii: stożki przesuwają, kostki skalują, pierścień obraca. Poziomo koralowy i zielony, w górę niebieski, obrót żółty.
- Kropka na krawędzi pokazuje, co przesuwa dana kostka. Przy ciągnięciu łączy je linia.
- Gdy środek elementu jest poza kadrem, gizmo staje przy brzegu obrazu.
- Tarasy i dachy o wielu bokach mają ramię przy każdej krawędzi, bo w środku leżałyby jedno na drugim.

## Ściany pod kątem

- Ściana rysowana między dwoma punktami przyjmuje ich kąt. Blisko 90° i 45° przyciąga się do nich.
- Ściankę działową i ścianę wolnostojącą można obrócić, także schody i stopnie (co 90°).
- Pomieszczenia dzielą się wzdłuż skosu i wracają po usunięciu ścianki.
- **Nie obraca się** ściana zewnętrzna, która zamyka dom.

## Dach

- Dotknięcie dachówek wybierało komin, okno albo ramę szczytu stojącą pod nimi. W pomiarze na siatce punktów dach trafiał się w 25–60% dotknięć, teraz w ponad 80% z trzech stron.
- Bardziej stromy: **Skaluj** i ramię kalenicy w górę albo **Obróć** (w górę stromiej). Cały dach wyżej: **Przesuń**.

## Działka

- Narożnik to gałka na słupku, bok to belka leżąca na płocie, brama i furtka to płyta w swoim otworze.
- Wybrany uchwyt ma strzałki: bok prostopadle do płotu, narożnik wzdłuż swoich dwóch boków, brama i furtka wzdłuż płotu.
- Dotknięcie płotu wybiera bok. Wcześniej dodawało narożnik; od tego jest teraz tylko „Dodaj narożnik”.

## Dźwięk

- Ptak śpiewa z miejsca, w którym jest widoczny, a głos leci razem z nim. Bliski jest głośniejszy, wyraźniejszy i częstszy.
- Mur, dachówki i płyty dostały nowe, cieplejsze brzmienia; dachówki rzadsze, bo wybrzmiewają.
- Grzechot fali słychać z miejsca, w którym jest grzbiet.
- Dźwięków nie dało się tu odsłuchać, sprawdzone są poziomy i przebieg.

## Taras

Dotknięcie puszcza falę po deskach i płytach, wiersz po wierszu, z dźwiękiem desek. Pod śniegiem taras tylko lekko się unosi, jak wcześniej.

## Sprawdzone

- Emulator: gizmo na balkonie, całej ścianie i dachu, nachylenie dachu zmienione łukiem z 40° na 60°, działka z wybranym bokiem i narożnikiem, fala na płytach tarasu.
- Przy okazji poprawione: podgląd zmiany robił się pomarańczowy po puszczeniu palca, choć zmiana się udawała, a liczba wybranego boku działki zasłaniała jego strzałkę.
- Silnik: każdy element sześciu domów (uchwyty do końca w obie strony), obracanie i rysowanie ścian pod kątem.
- **Nie sprawdzone:** brzmienie dźwięków, płynność na telefonie, obracanie ścianki palcem na ekranie (tylko w testach).
