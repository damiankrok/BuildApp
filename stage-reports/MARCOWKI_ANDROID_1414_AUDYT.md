# BuildApp 1414 · Audyt wydajności i zmiany w panelach

Kod przejrzało niezależnie trzech recenzentów: koszt GPU, praca trwająca po zakończeniu etapów, interfejs i przeskoki. Każdy wniosek został sprawdzony w kodzie, a zachowanie Filamenta w źródłach wersji 1.75.1. Niczego nie zmierzono na telefonie, więc zyski w milisekundach są szacunkami.

## Co pracowało niepotrzebnie

| Wniosek | Zmiana |
| --- | --- |
| „DPCF” w Filamencie 1.75 uruchamia po cichu PCSS: mapa 2048² w half-float z łańcuchem rozmyć, w każdej klatce, więcej pikseli niż ekran | `PCF`: jedno przejście głębi. Cienie mają węższy półcień |
| Bufor HDR 16-bit z 4 próbkami | R11G11B10F, połowa pamięci i przepustowości |
| Skalowanie z 1413 opierało się na czasie GPU, którego Filament na Adreno nie mierzy; każdy krok realokował bufory i zmieniał ostrość | jedna stała skala dla okna |
| Dym z kominów rysował pełne klatki bez końca, także przy wyłączonym „Żywym domu” | gdy dom odpoczywa (ok. 3,5 minuty bez dotyku), stoi |
| Kołysanie, ludziki, chmury i dym budziły renderer każde własnym zegarem | wspólny krok ok. 33 ms |
| Okna uchylające się same i fala dachówek szły z pełnym odświeżaniem ekranu | 30 i 60 kroków na sekundę |
| Dom rysowany z pełną częstotliwością za nieprzezroczystym ekranem ładowania | 24 klatki na rozgrzanie, reszta po odsłonięciu |
| Zmiana pory dnia liczyła ok. 2 mln wartości nieba na głównym wątku i przepisywała 273 części domu | niebo pakowane w tle, 4 ostatnie zostają na GPU, zmienia się tylko światło i połysk szyb |
| Druga winieta na cały ekran nad trybem kinowym | usunięta |
| Aplikacja bez profilu kompilacji własnego kodu | `baseline-prof.txt`: o 2477 klas więcej niż w 1413 |
| Ekran ładowania i klawiatura składały interfejs od nowa w każdej klatce | czytane tylko przy rysowaniu |
| Otwarcia okien, obróbki i podział na elementy liczone przy wysyłaniu na GPU | liczone wcześniej, w tle |

## Co zostaje

- Silnik 3D jest nadal tworzony od nowa przy zmianie domu, a model idzie na GPU w jednym kawałku na głównym wątku. To główny podejrzany w ANR „powrót podczas ładowania”; wymaga osobnego etapu.
- R8 wyłączone: do włączenia po ręcznym przejściu całej aplikacji.
- FXAA razem z MSAA: do porównania na telefonie.

## Panele i światło

- **Pora dnia:** tarcza 24 h, południe na górze. Słońce idzie płynnie, noc ma pełny księżyc. „Teraz” idzie za zegarem telefonu. Zapis z 1413 przechodzi na odpowiednią godzinę.
- **Pogoda:** suwak Słońce, Chmury, Deszcz, Śnieg, Mgła, Na żywo. Ostatni pokazuje pogodę ze stacji najbliższej telefonowi albo wybranej z listy.
- **Przejścia:** przy zmianie wyglądu, pory lub pogody ostatni obraz domu przenika w nowy (0,46 s).
- **Kamera:** dom przesuwa się raz i sprężyście; wysokość panelu pogody już go nie rusza.
- **Ładowanie:** jeden koniec łuku ucieka prawie na pełne koło, drugi go goni do krótkiej kreski.
- **Panel logo:** bez „Koszty” i „Źródło”. Dom dodany z linku zachowuje wiersz źródła, bo tam jest usuwanie.
- **„Dodaj koszt”:** lista kategorii, rodzaju i etapu nakłada się na kartę, nic pod nią się nie przesuwa.
- **Szyby:** otwierane skrzydła nie wycinają szyb za sobą; przezroczyste szkło nie zapisuje już głębi.
