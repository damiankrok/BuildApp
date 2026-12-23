# BuildApp 1418 · Silnik edycji: ściany, otwory, pokoje, kondygnacje, wykończenie

Silnik działa na wszystkich sześciu oddanych domach. Zmienia przyjęty model, a scena jest z niego liczona. Nic nie poprawia siatki.

## Co można zrobić
- **Ściana zewnętrzna**: odsunąć i przysunąć, wydłużyć z obu końców, złapać za róg, pogrubić, podnieść razem z kondygnacją, przeciąć i wysunąć kawałek (ścianka boczna powstaje sama), zmienić kolor i materiał jednej ściany, strony domu albo całego domu.
- **Ścianka działowa**: przesunąć, wydłużyć, przeciąć, usunąć, dodać. Pokoje dzielą się i łączą same; większy zachowuje nazwę.
- **Okno, drzwi, brama, przejście**: miejsce, szerokość, wysokość, parapet, rodzaj, liczba skrzydeł, sposób i strona otwierania, kolor ramy; kopia, usunięcie, dodanie w miejscu dotknięcia na wysokości pozostałych.
- **Okładzina na ścianie**: dodać, przesunąć, zmienić rozmiar, kolor, usunąć. To, co pod nią, zostaje.
- **Kondygnacja**: wysokość; wszystko powyżej idzie razem z nią.

## Dokładne ustawianie
- **Wymiar wpisany z klawiatury** wchodzi co do milimetra i do niczego się nie przykleja. Wpisać można każdą liczbę, którą zmienia uchwyt.
- **Miary jak od taśmy**: od okna do końców ściany i do najbliższego okna obok; od ścianki do ścian po obu stronach; od ściany zewnętrznej w głąb pokoju. Silnik podaje też, gdzie tę miarę narysować.
- **Prowadnice** przy przeciąganiu: linia i lico ściany, krawędź i środek innego okna (także piętro wyżej), kalenica, okap, brzeg stropu, środek ściany, równe odstępy, symetria, ta sama wysokość, ta sama szerokość. Najwyżej osiem na kierunek, od najbliższej.
- **Dodawanie** w miejscu dotknięcia dociąga do prowadnicy bliższej niż 20 cm, inaczej do pełnych 5 cm.
- Te same prowadnice są gotowe dla dachów, słupów i tarasów (`packages/editing/src/snapping.ts`).

## Jak to jest pilnowane
- Dziennik zmian zapisuje się pierwszy i w całości; model i scena wynikają z niego i dają te same bajty po odtworzeniu.
- Cofanie działa także po zamknięciu aplikacji, również cofnięcie „przywróć dom”.
- Krok, który nie pasuje do nowszego domu, jest pominięty, zachowany i zgłoszony.
- Granice uchwytu są sprawdzone próbą: do granicy zmiana przechodzi, dalej silnik odmawia i mówi, o co chodzi.

## Czego nie ma
- Wysunięcia kawałka ściany dalej, niż sięga okap, pod dachem kopertowym: silnik odmawia (`ROOF_WOULD_BREAK`).
- Dobudowania całego pomieszczenia jednym ruchem.
- Ścian ukośnych: silnik odmawia (`UNSUPPORTED_SHAPE`). Żaden z oddanych domów ich nie ma.
- Obejrzenia na telefonie; sprawdzone na rysunkach przed i po.

## Liczby
- Próba każdej ściany, otworu, okładziny, pokoju i kondygnacji sześciu domów, każdy uchwyt w obu końcach i w środku, każdy wybór i każde działanie: **7396 zmian dobrych, 251 odmów z powodem, 0 błędnych**. 1153 zmiany ustawiono i cofnięto do tego samego kształtu.
- Wpisana odległość: w każdym domu dokładnie tyle, ile wpisano (0 różnic).
- Czas na tym serwerze przy obciążeniu: opis ściany 40–70 ms, okna 6–25 ms, podgląd 20–85 ms, zapis zmiany 80–320 ms.
- Domy bez zmian dają te same sceny co przedtem, bajt w bajt.
