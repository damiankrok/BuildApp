# BuildApp 1418 · Silnik edycji: ściany, otwory, pokoje, kondygnacje, wykończenie

Silnik działa na wszystkich sześciu oddanych domach. Zmienia przyjęty model, a scena jest z niego liczona. Nic nie poprawia siatki.

## Co można zrobić
- **Ściana zewnętrzna**: odsunąć i przysunąć, wydłużyć z obu końców, złapać za róg, pogrubić, podnieść razem z kondygnacją, przeciąć i wysunąć kawałek (ścianka boczna powstaje sama), zmienić kolor i materiał jednej ściany, strony domu albo całego domu.
- **Ścianka działowa**: przesunąć, wydłużyć, przeciąć, usunąć, dodać. Pokoje dzielą się i łączą same; większy zachowuje nazwę.
- **Okno, drzwi, brama, przejście**: miejsce, szerokość, wysokość, parapet, rodzaj, liczba skrzydeł, sposób i strona otwierania, kolor ramy; kopia, usunięcie, dodanie w miejscu dotknięcia na wysokości pozostałych.
- **Okładzina na ścianie**: dodać, przesunąć, zmienić rozmiar, kolor, usunąć. To, co pod nią, zostaje.
- **Kondygnacja**: wysokość; wszystko powyżej idzie razem z nią.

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
WYNIKI
