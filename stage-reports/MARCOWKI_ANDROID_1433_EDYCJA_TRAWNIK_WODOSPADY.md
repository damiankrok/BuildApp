# BuildApp 1433 · Prosta edycja, ławy i strop, start bez przycięć, trawnik 3D z robotem, wodospady, raport PDF

OWNER: punkty 2, 4 i 6 z listy pomysłów; przycinanie domu przy starcie; ładniejszy trawnik, robot koszący ze stacją, nierówny teren i jego wyrównanie jako etap; ławy lane raz, w szalunku szerszym niż ściana; strop lany ze zbrojeniem przed betonem; więcej elementów modułowych; audyt wodospadów i tła świata; audyt edycji elementów zewnętrznych.

## Edycja domu
- Rama szczytu nie jest już jedną obwódką. Każdą nogę bierze się osobno: długość do przodu, szerokość, wysokość, wygląd, usunięcie. Noga sama zatrzymuje się na krawędzi wysuniętego balkonu.
- Nowa „Ściana na zewnątrz”: na działce, tarasie, balkonie albo prostopadle do domu.
- Balkon i taras przesuwa się w całości, w bok i do przodu.
- Panel: jeden rząd słów (Przesuń, Wymiary, Kształt, Obróć, Wygląd), pod nim najwyżej dwa pola obok siebie z minusem i plusem. Nic nie przewija się w bok i nic nie leży poza ekranem.
- Pod palcem zostają cofnięcie, „Dodaj” i „Gotowe”. Reszta jest w menu ⋮.
- Wybór ramy jest ponad dwa razy szybszy (0,55 s → 0,23 s na komputerze). Gdy silnik padnie w trakcie pytania o element, aplikacja pyta jeszcze raz; wcześniej mogła podstawić cały parter.

## Budowa
- Ławy leje się raz. Szalunek jest szerszy niż ława, a ława szersza niż ściana.
- Strop lany: szalunek ze stemplami, zbrojenie, potem beton.
- Audyt modułów: ściany, więźba, dachówka, taras, stropy i ogrodzenie budują się z pojedynczych kawałków. Brakowało nadproży: teraz nad oknem i drzwiami kładzie się jedna belka oparta na murze z obu stron, a pustaki ją omijają.
- Surowe pustaki nad dachem garażu i po wewnętrznej stronie attyki zostawały mimo gotowej elewacji. Mapa wnętrz zna teraz wysokość dachu nad każdym miejscem: ściana ponad nim jest elewacją.
- Teren kupionej działki jest nierówny. „Wyrównanie terenu” to osobny etap i koszt.

## Trawnik i robot
- Źdźbła jako bryła, wyższe kępy i fale od wiatru. Na telefonie rozgrzanym albo oszczędzającym baterię trawy jest mniej.
- Robot koszący ze stacją. Jeździ, omija rośliny i podjazd, wraca na stację. Pojawia się po dodaniu jego kosztu.

## Wodospady i świat w oddali
- Woda spływa pasmami po półkach skalnych, rozbija się i pieni, jest mgła i krople. Wodospady są też na sąsiednich wyspach.
- W oddali: zamek, pagoda, wiatrak, osada, most linowy i balon.

## Start aplikacji
- Przyczyna przycięcia: karta graficzna przygotowywała materiały domu w tej samej chwili, w której dom zaczynał się ruszać, zwykle po instalacji albo aktualizacji. Teraz dzieje się to przed wejściem domu.

## Koszty i dom po budowie
- „PDF” w kosztach: raport z sumą, podziałem i numerowanymi wydatkami, opcjonalnie z paragonami.
- Do kosztu można dodać zdjęcie paragonu i datę końca gwarancji.
- „Gwarancje i przeglądy”: komin i wentylacja, gaz i ogrzewanie co rok, budynek i elektryka co 5 lat oraz własne. Przypomnienia trzeba włączyć samemu.
- Pięć krótkich kart przy pierwszym uruchomieniu; wracają z ⋮ → „Pomoc, dane i licencje”.

## Czego nie ma
- Noga przedniej ramy stojąca na garażu domu pokazowego nie da się wychylić: na drodze stoi balkon.
- Okna dachowe tylko na połaciach równoległych do osi rzutu.
- Logowania i kopii w chmurze (odłożone).

## Sprawdzenie
- Testy Androida: 1352, 0 błędów, 4 pominięte. Lint: 0 błędów, 82 ostrzeżenia (o 4 więcej niż w 1432, same uwagi o stylu).
- Silnik edycji: 276 przeszło, 9 pominiętych. Architektura: 19 znanych wcześniej błędów, żadnego nowego. Typy TypeScript bez błędów.
- Emulator (`LookTest`): dom, trawnik, robot na stacji, cztery widoki w dal, pięć etapów budowy, panele edycji, karta przeglądów i kosztu.
- W oddali na zdjęciach widać zamek, pagodę i wieżę z wodospadami. Wiatrak, osadę, most i balon sprawdzają testy, nie zdjęcia.
- APK 1433: podpis bez zmian, wyrównanie 16 KB, cztery uprawnienia.

Niesprawdzone na prawdziwym telefonie:
- płynność trawnika i startu przy 120 Hz,
- okno PDF i przypomnienia w czasie,
- powiększona czcionka systemu.

Na emulatorze na styku ścian widać miejscami jasną przerywaną kreskę. Na zrzucie z telefonu z wersji 1432 jej nie ma.
