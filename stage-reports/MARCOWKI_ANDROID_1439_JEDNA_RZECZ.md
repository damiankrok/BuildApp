# Android 1439 — jedna rzecz to jeden element, a edycja nie liczy domu od nowa

OWNER: „nie mogę przesunąć belki w lewo w momencie, jak przestawiłem balkon (…) dlaczego to jest jako jeden element, skoro
dach jest osobno (…) ściana powierzchnia to powinna być powierzchnia, a nie takie coś osobne (…) zoptymalizuj aplikację”.

## Belka nad garażem

- Pas nad bramą był w modelu grubym brzegiem płaskiego dachu, dlatego zaznaczał się razem z nim, a jego ruch kończył się na
  krawędzi dachu. Teraz jest osobną belką z własną okładziną od spodu i własną obróbką z blachy.
- Ma cztery osobne boki. Po odsunięciu balkonu wydłuża się w lewo; dopóki balkon tam jest, kończy się na nim.
- Idzie ze ścianą, przy której leży, a blacha układa się na nowo po każdej zmianie.

## Ściana jako jedna powierzchnia

- Kwadrat w rogu garażu był czołem tego pasa, wsuniętym w bok domu. Ściana boczna idzie teraz do samej góry, a belka kończy się
  za nią. W tej płaszczyźnie jest już tylko ściana.
- Okładziny i ciemne pola na elewacjach były cienkimi płytkami przed ścianą. Teraz są częścią powierzchni ściany: ta sama
  bryła, ten sam element, inny kolor w swoim miejscu.
- Powtórzone wpisy tego samego wykończenia i ich paski węższe niż 5 cm są scalane.
- Ściana, która w większości stoi wewnątrz domu, ma obrys i malowanie tam, gdzie wychodzi na zewnątrz.
- To zwykłe reguły przygotowania domu, nie wyjątek dla domu pokazowego. Trzy starsze, zapieczętowane domy testowe, których nie ma
  w wydaniu, zachowują dawne płytki.

## Szybkość

Silnik przy każdym ruchu palca liczył cały dom od nowa. Teraz liczy to, co się zmieniło.

| Podgląd ruchu (mediana, komputer) | 1438 | 1439 |
|---|---|---|
| balkon | 40 ms | 7 ms |
| okno | 19 ms | 7 ms |
| ścianka działowa | 19 ms | 8 ms |
| płaski dach | 22 ms | 10 ms |
| dach główny | 26 ms | 18 ms |
| ściana garażu | 35 ms (najdłużej 161) | 25 ms (najdłużej 36) |
| ściana szczytowa | 36 ms | 34 ms |

Rysowanie w czasie edycji: najwyżej 60 klatek na sekundę zamiast 120, pytania do silnika najwyżej 25 razy na sekundę (ruch między
odpowiedziami prowadzą sprężyny), bufory przesuwanego elementu zostają, a ogród zatrzymuje się 6 sekund po ostatnim dotyku.

Zatwierdzenie zmiany (140–210 ms na komputerze) i szukanie zakresu ruchu dachu głównego są prawie tak długie jak wcześniej.

## Rust

Nie teraz. Obraz rysuje Filament, który już jest kodem natywnym C++. Silnik zwalniał, bo powtarzał pracę, a nie przez język.
Przepisanie wszystkich reguł domu byłoby długie i ryzykowne. Jeżeli po pomiarze na telefonie zostanie jedno wąskie miejsce,
można przenieść do kodu natywnego tylko je.

## Sprawdzone

- Silnik edycji: 382 testy, 9 pominiętych. Geometria, model i sceny: 437. Analizator: 1030.
- Aplikacja: 1401 testów, 0 błędów, 3 pominięte. Lint: 0 błędów.
- Emulator, przed ostatnią poprawką malowania: belka zaznacza się sama, ma własny obrys i własne „Usuń”. Po usunięciu
  balkonów daje się wyciągnąć w lewo nad ścianę z drewna. Róg i bok garażu to jedna gładka powierzchnia bez kwadratu.
- Testy złapały dwa skutki uboczne wydzielenia belki i oba są naprawione. Belka traciła światło pod spodem, fakturę ściany
  i miejsce w etapach budowy. Słupek, belka i czoło balkonu przestały być malowane razem. Tę drugą poprawkę
  sprawdzają testy silnika, nie zdjęcia z emulatora.
- Dom już edytowany: zapisane zmiany są odtwarzane na nowym modelu, więc on też dostaje osobną belkę. Pomalowany bok
  dawnego pasa przechodzi na belkę.
- Nie zmierzono: nagrzewania i płynności na prawdziwym telefonie. Czasy podglądu pochodzą z komputera.
