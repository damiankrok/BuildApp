# BuildApp 1434 · Materiały z fakturą, rzeźbienie terenu, zdjęcie na ścianie, początek ścieżki, rzut ze zdjęcia

OWNER: wczytywanie stoi na 96%; szkło balkonu tylko w górę i w dół; zdjęcie ma leżeć na ścianie zamiast znacznika; początek ścieżki i podjazdu ustawiany ręcznie; teren do rzeźbienia i do wyłączenia; trawa od wiatru z pogody i ślad koszenia; lepszy robot na różnych działkach; „edytuj materiały” z fakturą; lepszy odczyt planu.

## Wczytywanie
- Postój na 96%: 1433 czekała tam do 6 s, aż karta graficzna przygotuje materiały, a pasek stał. Teraz czeka najwyżej 1,8 s i pasek idzie z postępem tej pracy.
- Plac budowy, mapa gruntu i rośliny liczą się obok siebie, a na plac budowy nikt już nie czeka.
- Pomiar na emulatorze (bez wsparcia sprzętowego, więc liczy się tylko porównanie): otwarcie domu 387 s przed rozłożeniem obliczeń, 351 s i 377 s po nim; samo wyliczanie domu 277 s, potem 234 s i 248 s. To niewiele więcej niż rozrzut pomiaru. Pewny zysk to krótsze czekanie na końcu paska. Na telefonie nie było mierzone.
- Aplikacja zapisuje w dzienniku czas każdego kroku otwarcia („house opened”).

## Edycja domu
- Kolor i materiał całego boku dochodzą do narożników domu: koniec ściany prostopadłej, który leży w tej samej płaszczyźnie, dostaje to samo wykończenie. Okładzina elewacji nie wchodzi do pokoju za ścianą.
- „Całą elewację” i „Cały dom” obejmują też pasy innego wykończenia położone na części ściany (na przykład deski przy wejściu). Wcześniej taki pas zostawał po staremu. „Tylko to” działa bez zmian.
- Pod okapem zostaje wąski pas w kolorze dachu: należy do dachu, nie do ściany.
- Domy z materiałami wybranymi wcześniej pokażą nowe narożniki po następnej zmianie w edycji.
- Balustrada ma „Długość” obok „Wysokości”. Koniec można wyciągnąć do krawędzi balkonu i do ściany.
- „Materiały” w edycji: dotyka się elementu i od razu wybiera kolor i materiał, dla tej części, całego boku albo całego domu.
- Cegła, kamień, deska, beton i tynk mają fakturę, która łapie światło jak mapa normalnych. Działa też na kominach, słupach, stopniach, balkonie i tarasie. Okna i drzwi mają same kolory: wzór przesuwałby się po ruchomym skrzydle.

## Zdjęcia
- Zdjęcie z ustawionymi rogami leży na ścianie wyprostowane, dokładnie w zaznaczonym miejscu. Znacznik zostaje tylko dla zdjęć bez rogów.

## Działka i ogród
- Początek ścieżki i podjazdu to własne uchwyty, niezależne od wykrytych drzwi i bramy.
- „Rzeźbienie”: napełnij, zbierz, wygładź, z wielkością i siłą pędzla. „Nierówny teren” można wyłączyć.
- Przy rzeźbieniu siatka gruntu nie idzie po domu, a podjazd widać jako obrys.
- Teren wokół domu zostaje równy. Wyrównanie działki idzie razem z ogrodem.
- Trawa gnie się z wiatrem i jego kierunkiem z pogody. Za robotem jest krótsza i odrasta stopniowo, daleko za nim.
- Robot przejeżdża przez podjazd i ścieżkę, omija rośliny, jedzie po nierównościach. Na czterech różnych działkach kosi 93–99% trawnika (przedtem na dwóch z nich 71% i 93%).

## Rzut ze zdjęcia
Pomiar na 17 rzutach, z których 11 daje się w ogóle odczytać. Liczba to zgodność obrysu z odczytem równego skanu.

| zdjęcie | przedtem | teraz |
|---|---|---|
| równy skan | 1,00 | 1,00 |
| przekrzywione o 3° | 0,36–0,95 albo nic | 0,79–1,00 |
| przekrzywione o 7° | zwykle nic | 0,79–1,00 |
| z cieniem | 0,20–0,62 | 1,00 |
| krzywe i z cieniem | 0,20–0,60 | 0,93–1,00 |
| ściany z samych linii | 0–0,30 albo nic | 0,31–0,99 |

Krzywe zdjęcie rzutu ze ścianami z samych linii nadal bywa odczytane źle. Fronty analizator czyta jak dotąd: to nie zostało zmienione.

## Sprawdzenie
- Testy jednostkowe Androida: 1365 uruchomionych, 0 błędów, 4 pominięte (na ostatecznym kodzie).
- Lint: 0 błędów, 82 ostrzeżenia. TypeScript kompiluje się bez błędów.
- Testy edycji domu: 302 przeszły, 9 pominiętych. Geometria: 137 przeszło. Scena telefonu: wszystkie przeszły.
- Testy architektury: 339 przeszło, 19 nie przechodzi, te same co przed tym etapem.
- Emulator (dom przykładowy): obejrzane zdjęcie na ścianie z przodu, uchwyty początku ścieżki i podjazdu, panel rzeźbienia, cegła, kamień, deski i beton, uchwyty balustrady. Poprawka „Całą elewację” powstała po tym przebiegu i jest sprawdzona testem na siedmiu domach, nie obrazem.
- Nie sprawdzono na telefonie: czasu otwierania, płynności ani dźwięku.
