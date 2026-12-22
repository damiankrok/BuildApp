# BuildApp 1415 · Etapy domu: od wykopu do malowania

Dom pokazuje to, co zapłacone i co zaznaczone w etapach. Stan jest wyliczany przy każdym otwarciu. Nic się nie zapisuje i nic nie zmienia w zapisanym postępie ani w kosztach.

## Co widać

| Zapłacone lub zaznaczone | Na działce |
| --- | --- |
| Nic o domu | gotowy dom, jak dotąd |
| Wykop, roboty ziemne, humus | dziura 2 m w kształcie domu, warstwy ziemi na ścianach, hałdy obok, jeśli jest miejsce |
| Ławy, zbrojenie, beton | betonowe ławy na dnie wykopu |
| Bloczki, ściany fundamentowe, izolacja | ściany fundamentowe na ławach |
| Płyta, „fundamenty” albo nazwa, która nic nie mówi | wykop zasypany, płyta |
| Ściany | pomarańczowe pustaki z zaprawą, bez okien, drzwi i dachu |
| Strop, dach, okna i drzwi | kolejno dokładane, ściany nadal z pustaków |
| Tynk, gładź, regipsy | wnętrze w wybranym wykończeniu, osobno dla domu, piętra albo pokoju |
| Styropian / elewacja | płyty z kołkami / kolor wybranego wyglądu |
| Malowanie, podłogi, łazienka, kuchnia | wnętrze białe |
| Ogród, trawnik | trawa, krzewy, ścieżka i pies. Bez tego równy, ubity grunt z kilkoma grudkami i kępkami trawy |
| Ogrodzenie | sam płot, na ziemi |

- „Wykop pod ławy” to wykop. „Wykop i ławy” to już ławy.
- Późniejszy koszt zakłada wcześniejszą konstrukcję: dachówka stawia mury i fundament. Płot ani rośliny nie budują domu.
- „Drobne” niczego nie budują. Projekt i formalności też nie.
- Etap „Fundamenty” w toku idzie za procentem: do 25% wykop, do 60% ławy, do 90% ściany fundamentowe.
- Drzewa stoją na budowie od początku. Domownik i kot wracają, gdy dom ma drzwi, a ogród jest zrobiony. Z komina budowy nie leci dym.

Pod kwotą jest wiersz, np. „Stan wg kosztów: ławy”, i przycisk **Cały dom**. Drugi raz wraca do stanu budowy.

## Animacja

Wejście i „Odtwórz budowę” idą: wykop, ławy, ściany fundamentowe, zasypanie z płytą, reszta jak dotąd, na końcu trawa. Poza tym stan stoi; nowy koszt pokazuje jeden krótki krok (do ok. 2,5 s). Przy wyłączonych animacjach zmiana jest od razu.

## Jak to działa

- `BuildState` łączy postęp i koszty (`BuildCosts`); czysty Kotlin.
- Wykop to prawdziwa bryła. Niewidoczne wieczko zapisuje tylko głębię, więc trawnik i skała wyspy nie wchodzą w dziurę. Działa z każdą wyspą, także z nową z 1414.
- Pustaki, tynki i beton rysuje jeden materiał na tych samych ścianach. Układ cegieł liczy się od początku ściany i od każdego otworu. Nie ma dodatkowej geometrii, więc dotyk i identyfikatory są te same.
- Który pokój jest za licem ściany, mówi mały rzut kondygnacji.
- Działka to najwyżej 7 rysowań i ok. 15 tys. trójkątów. W spoczynku nic nie liczy się co klatkę.
- Wymiary ław (60 × 40 cm), ścian fundamentowych, skarpy i pustaka to założenia pokazowe, nie projekt konstrukcji.

## Sprawdzenie

- Na `main` z nową wyspą: 872 testy JVM, 869 przeszło, 3 pominięte, 0 błędów. Lint: 0 błędów, 44 ostrzeżenia. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Nowe testy sprawdzają: nazwy kosztów z ogonkami i bez, kolejność, niezależność ogrodu, cele pokojowe, wykop w granicach działki (także przyciętej, okrągłej i ciasnej), ławy pod ścianami ośmiu domów, liczbę trójkątów i to, że „wszystko zapłacone” daje dom taki jak dotąd.
- Wygląd obejrzany w podglądzie Filamenta na komputerze, z tym samym kodem geometrii i materiałów: wykop, ławy, ściany fundamentowe, płyta, mury, wykończenia pokoi, ocieplenie, śnieg, noc, działka z cięciami, trzy domy oraz nowa wyspa. Skała nie wchodzi w wykop, a brzeg ziemi kruszy się nad nią.
- **W aplikacji nie widziano jeszcze niczego.** Jedyne uruchomienie na emulatorze przerwało się na ekranie ładowania. Do zobaczenia: każdy stan, animacja wejścia, wiersz pod kwotą i czytelność na telefonie. Czasu klatki nie mierzono.
- Tekstura ziemi miała ten sam błąd wysyłania mniejszych poziomów, który wyszedł przy wyspie 1414. Poprawione przed uruchomieniem.

## Czego brakuje

- W „Dodaj koszt” nie ma pola tynk / gładź / regipsy. Decyduje kategoria i nazwa; „Ekipa” w kategorii tynków to zwykły tynk.
- Sama więźba pokazuje cały dach, a same drzwi także okna.
- Ściany poddasza stoją bez stropu, dopóki strop nie jest zapłacony.
- W nocy dom w budowie nie ma lamp wewnątrz.
- Najwyżej 6 otworów na ścianę ma cegły dopasowane do krawędzi.
- Wyglądy techniczne i studyjne zostają w swoim prostym stylu; wykop i ławy są tam jednobarwne.
