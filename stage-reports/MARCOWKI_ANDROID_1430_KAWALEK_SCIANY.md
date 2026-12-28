# BuildApp 1430 · Kawałek ściany, kopia danych, przygotowanie do sklepu

OWNER: po usunięciu drzwi ma się dać usunąć tylko część ściany, np. przy jednym pomieszczeniu; do tego poprawki pod sklep Play.

## Kawałek ściany
- „Usuń” przy ścianie, która mija kilka pomieszczeń, zaznacza na czerwono tylko dotknięty kawałek. Kawałki dzielą się tam, gdzie dochodzą inne ściany i gdzie kończą się pokoje.
- Dotknięcie sąsiedniego kawałka dołącza go, a oba końce można przeciągnąć. „Całą ścianę” usuwa wszystko.
- Drzwi i okna nie są przecinane, resztka krótsza niż 30 cm znika razem z kawałkiem. Cofnięcie przywraca całość jednym ruchem.

## Kopia danych i licencje
- ⋮ → „Dane i licencje”: zapis wszystkiego do jednego pliku ZIP w miejscu wybranym przez użytkownika i wczytanie go na tym lub innym telefonie. W pliku są koszty, postęp, zdjęcia, zmiany w domach, przeanalizowane domy i ustawienia.
- Kopia jest sprawdzana w całości, zanim cokolwiek się zmieni. Uszkodzony, obcy albo nowszy plik niczego nie zmienia, a przerwane wczytanie kończy się przy następnym uruchomieniu.
- Kopia zapasowa Androida: koszty, postęp i ustawienia w chmurze; przy przenosinach na nowy telefon także zdjęcia i domy.
- Lista użytych bibliotek z pełnymi tekstami licencji.

## Pod sklep
- Aplikacja celuje w Androida 16 (SDK 36).
- Silnik JavaScript: Node 26.14.0 zamiast 18.20.4, który nie dostaje już poprawek bezpieczeństwa. Biblioteki mają strony 16 KB.
- `bundleRelease` ma osobną nazwę pakietu (na razie `pl.buildplan.app`), podpis tylko kluczem właściciela podanym z zewnątrz i nie pokazuje narzędzi deweloperskich analizatora.

## Czego nie ma
- Telefony 32-bitowe nie są już obsługiwane: nowy silnik nie ma dla nich wersji.
- Biblioteka zod została w wersji 3.25. Jej poprawka jest tylko w następnej dużej wersji, a aplikacja sprawdza nią dane własne albo o ograniczonym rozmiarze.
- Logowanie kontem Google i zapis w chmurze: następna wersja.

## Sprawdzenie
- Testy Androida: 1308, 0 błędów, 4 pominięte. Lint: 0 błędów, 74 ostrzeżenia (było 51; 33 z nich to reguła stylu `UseKtx`, a 6 dotyczy dostępnych nowszych wersji narzędzi).
- Silnik edycji: wszystkie testy przeszły; na sześciu domach każdy kawałek ściany da się usunąć i cofnąć.
- Nowy silnik uruchomiony na systemowych bibliotekach Androida 9, na procesorze komputera: edytor daje bajt w bajt te same odpowiedzi na sześciu domach, a analizator i odczyt liczb te same wyniki co na komputerze.
- Analizator: 93 testy przeszły, 1 nie. Porównuje on wynik z zapisem sceny testowego domu sprzed zmian w silniku; różnica to 40 trójkątów w jednej siatce i nie zależy od wersji Node.
- Testy architektury: 21 błędów, wszystkie obecne już w 1429 (m.in. nazwy domów w komentarzach).
- Kopia danych: zapis i odczyt, przerwane wczytanie w trzech miejscach, osiem rodzajów złych plików.
- APK: numer 1430, SDK 36, podpis jak w poprzednich wydaniach, wszystkie biblioteki 16 KB. Wydanie dla sklepu zbudowane i podpisane kluczem próbnym, który nie trafił do repozytorium.
- Na telefonie nie sprawdzono niczego: ta maszyna nie ma emulatora. Dotyczy to też startu nowego silnika i okna wyboru pliku.
