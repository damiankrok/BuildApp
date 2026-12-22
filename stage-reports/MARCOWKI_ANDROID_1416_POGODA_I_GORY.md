# BuildApp 1416 · Pogoda z okolicy, góry i chmury

## Pogoda „Na żywo”

Trzy publiczne źródła, każde pytane osobno. Brak jednego nie psuje pozostałych.

| Co | Skąd | Jak często |
| --- | --- | --- |
| Niebo i siła opadu | METAR najbliższego lotniska (NOAA) | co 10 minut |
| Czy pada tutaj i ile stopni | telemetria IMGW, najbliższa z 300 stacji (do 45 km) | co 10 minut |
| Śnieg na ziemi | poranny pomiar IMGW (06:00 UTC), 23 stacje w depeszach SYNOP u NOAA | co 3 godziny |

- Śnieg na ziemi nie zależy od opadu: zostaje, gdy przestanie padać. Pomiar starszy niż 31 godzin nie jest brany.
- Gdy lotnisko jest dalej niż 35 km, o tym, czy pada, decyduje miejscowy deszczomierz.
- Śnieg od deszczu odróżnia temperatura (do 0,8 °C) albo METAR.
- Dopóki nikt nie zmierzył świeżego śniegu, pokazuje się 1,5 cm. To założenie.
- Z „Moja lokalizacja” miejsce jest sprawdzane przy każdym wejściu do aplikacji. W telefonie zostaje tylko zaokrąglone do 0,1° (ok. 10 km). Do serwisów idą kody stacji.
- Suwak „Śnieg na ziemi” (0–60 cm) działa przy pogodzie wybranej ręcznie.

## Poprawiony błąd z 1415

Po „Mgle” nie dało się wrócić do „Śniegu”. Gest trzymał funkcję z chwili otwarcia panelu i uważał, że suwak nadal tam stoi. Test pilnuje, żeby taki zapis nie wrócił w żadnym pliku.

## Góry i chmury

- Pasma na horyzoncie to pola wysokości: granie z pofałdowanego szumu, potem kilkanaście tysięcy kropel deszczu żłobi żleby. Las i łąki na dole, skała wyżej, śnieg tam, gdzie może leżeć.
- Faktura skał rośnie z odległością, więc daleka ściana jest tak samo spękana jak bliska.
- Mgła w dolinach jest o ponad połowę rzadsza, a dno dalekich dolin wyższe. Wcześniej wyglądało to jak przerwa w chmurach.
- Usunięte: pionowa ściana chmur na jednym okręgu, szare płyty skał wystające z boku chmury, płaskie obrzeża pasm.
- Skały mają 78 tys. trójkątów (było 56 tys.), chmury 117 tys. (było 89 tys.). Wszystko jest wypieczone w `world.bin` (9,9 MB), więc telefon niczego nie liczy.

## Sprawdzenie

- Usługi pogodowe: kod aplikacji odczytał prawdziwe dane 22 grudnia (śnieg: 0 cm na wszystkich stacjach). Działania w samej aplikacji nie sprawdzono, bo emulator nie ma internetu.
- Góry i chmury obejrzane w podglądzie Filamenta z czterech stron, w dzień, o zmierzchu, nocą i w śniegu.
- Czasu klatki na telefonie nie mierzono.
