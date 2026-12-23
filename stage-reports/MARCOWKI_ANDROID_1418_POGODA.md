# BuildApp 1418 · Niebo, opad i śnieg osobno

Pogodę wybiera się z trzech niezależnych rzeczy: niebo, to, co z niego pada, i śnieg, który leży. Może więc padać śnieg przy słońcu.

## Panel

| Wiersz | Wybór |
| --- | --- |
| Tarcza godzin | jak dotąd; obok przełączniki „Teraz” i „Na żywo” |
| Niebo | Słońce, Trochę chmur, Pochmurno, Mgła |
| Opad | Deszcz albo Śnieg, obok suwak siły; ponowne dotknięcie wyłącza |
| Śnieg na ziemi | 0–60 cm |

- „Na żywo” ustawia wszystkie trzy z pomiarów. Dotknięcie dowolnego suwaka przejmuje sterowanie od tego miejsca.
- Śnieg zostaje, gdy przestanie padać. Znika dopóki nie zsunie się suwaka do zera.
- Wybór zapisany w 1417 przechodzi bez zmian: „Deszcz” to pochmurno i deszcz, „Śnieg” to pochmurno, śnieg i 20 cm.

## Co widać

- **Trochę chmur:** białe chmury na niebieskim niebie, płyną razem z morzem chmur.
- **Śnieg w słońcu:** płatki mają jasną i ciemniejszą stronę, więc widać je na jasnym niebie. Co jakiś czas któryś błyśnie.
- **Deszcz w słońcu:** krople łapią światło. Gdy słońce stoi niżej niż 42°, po przeciwnej stronie jest tęcza. Wyżej jej nie ma, tak jak naprawdę.
- **Mgła:** gęstnieje od domu w głąb i zakrywa góry. Wcześniej była tylko półprzezroczystą nakładką.
- **Mróz:** leżący śnieg iskrzy w słońcu i słabiej pod księżycem. Punkty zapalają się i gasną przy ruchu kamery, a stoją, gdy kamera stoi. W cieniu, pod chmurami i w deszczu nie ma ich wcale.
- **Śnieg w deszczu:** szary, szklisty, niższy o ok. jedną czwartą.
- **Kolor śniegu:** w słońcu był beżowy, jest biały z niebieskim cieniem. O zmierzchu i pod chmurami jaśniejszy.
- Pod ciężkim niebem, gdy słońce jest nisko (8°, a przy opadzie 11°), lampy zapalają się wcześniej.

## Jak to działa

- `HouseWeather`: `sky`, `falls`, `fall`, `cover` oraz wartości dla innych części: `clouds`, `rainNow`, `snowNow`, `wind`.
- METAR podaje niebo i opad osobno, np. `-SN SCT020`. Czytany jest też wiatr i temperatura. Śnieg tylko nawiewany (`DRSN`) nie jest opadem, grad liczy się jako deszcz.
- `heaven.mat`: jeden trójkąt na tle nieba, chmury z obrazka, który aplikacja już ma. `bow.mat`: pierścień tęczy, w scenie tylko wtedy, gdy ją widać.
- Zmiana chmur, śnieg przy słońcu i siła opadu to tylko liczby dla światła. Nie powstaje nowe niebo ani nowe materiały.
- `snow.mat`: iskry liczone w świetle słońca, więc cień je gasi. Materiał urósł o ok. 3,5 KB. Dwa nowe mają po 27 KB.

SPRAWDZENIE

## Czego nie sprawdzono

- **W aplikacji nikt tego jeszcze nie widział**: ani przejść, ani „Na żywo” na prawdziwych danych.
- Czasu klatki na telefonie nie mierzono. Najdroższe są iskry przy zbliżeniu na śnieg i chmury na dużym kawałku nieba.
- Iskry i chmury w wersji na telefon są skompilowane, ale nie rysowane.

## Czego brakuje

- Drzewa, skały i góry nie iskrzą. Te materiały nie liczą odbić i kosztowałoby to osobny rachunek na każdy piksel.
- Tęcza ma 84° średnicy, więc na ekranie mieści się tylko jej część.
- Płatki i krople rysują się na ekranie, nie w scenie: nie chowają się za dom.
- Topniejący w deszczu śnieg nie ubywa sam. Grubość ustala suwak albo pomiar.
