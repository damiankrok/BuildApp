# BuildApp 1412 · Soczewka dotyku bez ucinania

Gałąź od `56326394` (wydanie 1411). Zmiany tylko w chromie interfejsu (`ui/`), bez renderera, prezentacji i analizatora.

## Dlaczego dolny panel się ucinał

Przyczyną nie była sama soczewka. Panel „Wydano / Dodaj koszt" i oś etapów w dolnej półce (`HomeShelf`) chowały się przez modyfikator `reveal`. Mierzył on część w pełnym rozmiarze, ale układał ją w pasie o wysokości `wysokość × postęp` i przy postępie poniżej 1 włączał `graphicsLayer { clip = true }`. Kolumna jest wyrównana do dołu półki, więc przy chowaniu górna krawędź schodziła w dół, a dolna część szkła była cięta na sztywno wzdłuż stopy półki, kilkadziesiąt dp nad dolną krawędzią ekranu. To widać na zrzucie OWNER-a. To samo przycięcie obcinało też cień pod szkłem i wybrzuszenie soczewki, gdy palec trzymał panel podczas przeciągania.

Druga, pokrewna przyczyna: kilka ruchomych warstw ze szkłem zanikało przez `graphicsLayer { alpha }` w domyślnej strategii. Przy alfie mniejszej niż 1 Compose rysuje wtedy kopię poza ekranem przyciętą do granic węzła. Dotyczyło to całej półki, listy domów, arkusza statystyk, wiersza przycisków osi etapów, linii statusu i treści panelu doku. Cień (do 22 dp pod szkłem) i margines soczewki były wtedy ucinane prostą krawędzią.

## Poprawka

- `reveal` nie przycina już niczego. Kolumna nadal robi miejsce na `wysokość × postęp`, a część rysuje się w całości od góry tego miejsca. Reszta wystaje w dół i płynnie zanika (`ShelfReveal`, `smoothstep(postęp)`, `ModulateAlpha`). Panel zjeżdża w dół razem z uchwytem i znika, zamiast chować się za niewidoczną krawędzią.
- Zanikanie warstw ze szkłem wymienionych wyżej korzysta z `CompositingStrategy.ModulateAlpha`, tak jak już robiły to dok i nagłówek. Alfa dotyczy rysowania, bez kopii przyciętej do granic.
- Margines bufora soczewki obejmuje teraz faktyczny zasięg rysowania szkła poza jego granicami: najgłębszy cień (`Depth.panel` z opadem 0,4) i linię kontaktu, czyli 23,4 dp. Dochodzi do tego największe przesunięcie od soczewki `0,286 · s · R` i 2 px na filtrowanie. Dawne 12 % promienia nie wystarczało na cień paneli nawet przy promieniu 156 dp, a przy małych soczewkach byłoby kilka dp.

## Nowy promień

`R = clamp(0,62 · √(szerokość · wysokość), 20 dp, 109 dp)`, czyli maksimum wynosi 70 % dawnych 156 dp. Siła `s = 0,21 · (0,6 + 0,4 · t)`, gdzie `t = (R − 20) / (109 − 20)`. Duży panel daje około 1,27× pod palcem, a mały słabiej.

| Panel (przybliżony rozmiar) | R | Powiększenie | Wysunięcie krawędzi |
| --- | --- | --- | --- |
| Kapsuła „Dopasuj" + ⋮ (97 × 48 dp) | 42 dp | 1,17× | 1,8 dp |
| Okrągły przycisk etapów (48 × 48 dp) | 30 dp | 1,16× | 1,2 dp |
| Pigułka domu z logo (≈ 184 × 62 dp) | 66 dp | 1,20× | 3,2 dp |
| Oś etapów (≈ 395 × 56 dp) | 92 dp | 1,24× | 5,1 dp |
| Dolny panel „Wydano" (≈ 395 × 80 dp) | 109 dp (limit) | 1,27× | 6,5 dp |
| Arkusz statystyk | 109 dp (limit) | 1,27× | 6,5 dp |

Dla porównania w wersji 1411 każdy panel miał R = 156 dp i wysunięcie do 9,4 dp. Rozmiary paneli są szacunkowe dla ekranu o szerokości około 411 dp. Na węższym telefonie dolny panel dostaje nieco mniej, na przykład około 103 dp przy szerokości 360 dp.

## Testy

`LensProfileTest` sprawdza:

- limit 109 dp dla dużych paneli,
- małą soczewkę dla ⋮, logo i przycisków,
- monotoniczność promienia,
- słabsze powiększenie małych soczewek,
- zmieszczenie cienia i przesunięcia w buforze przy gęstościach od 1 do 4,
- rysowanie części półki w całości na każdym kroku chowania,
- bufor soczewki, który podąża za przesuwanym panelem.

## Czego nie sprawdzono

Nie sprawdziłem tego na urządzeniu. W tym czasie emulator `emulator-5570` był zajęty przez innego agenta pracującego nad sceną. Do potwierdzenia na urządzeniu zostają:

- chowanie i wysuwanie półki w trzech pozycjach,
- lista domów,
- arkusz statystyk,
- dotyk na ⋮ i na logo.

Na API 33+ do sprawdzenia jest też wygląd `ModulateAlpha` podczas zanikania. Tekst na szkle jest wtedy przez chwilę półprzezroczysty osobno od tła. Rozmiary w tabeli wyliczyłem z układu, a nie zmierzyłem na ekranie.
