# Android 1399 · Marcówki, szkło, plan i pogoda

Kod aplikacji na gałęzi `main` pochodzi z rewizji `4f40ab0c28fb0c0d372e50064a7e43a1d455fb2f`. Punkt wyjścia to `29f16b2`, czyli osobny prototyp WebGL. Wersja Android korzysta z Compose, Filamentu oraz prawdziwego rejestru kosztów. Kod prototypu pozostaje osobnym materiałem porównawczym. Nie przenosimy do instalacji danych wprowadzonych w prototypie.

## Co sprawdzić w telefonie

1. Na ekranie domu dotknij znaku Marcówek. Znak jest większy i korzysta z warstw wektorowych bez kwadratowego tła. Nad listą domów pojawiają się skróty do wyglądów. Formularz analizy linku, lista domów i inne style pozostały dostępne.
2. Wybierz **Kinowy**. Przycisk pod narzędziami w prawym górnym rogu otwiera światło i pogodę. Na krótkim ekranie skorzystaj z menu z trzema kropkami. Porównaj dzień, zmierzch i noc, obracając model w stronę wejścia oraz ogrodu. Na pierwsze porównanie tryb kinowy ma ustawiony zmierzch. Wcześniejszy wybór stylu aplikacji pozostaje w mocy.
3. Porównaj ręcznie chmury, deszcz, mgłę i śnieg. Potem wybierz stację lub „W pobliżu”. Sprawdź odmowę uprawnienia, brak sieci oraz przywrócenie ręcznego podglądu. Wybór stacji włącza automatyczną porę dnia. Można ją także zmienić niezależnie od pogody.
4. Na standardowym ekranie w pionie dotknij kwoty, aby otworzyć rejestr. „Dodaj koszt” prowadzi bezpośrednio do formularza. Zmiana liczby zachowuje animację licznika. Formularz korzysta z istniejącego zapisu, więc wpisanie próbnego wydatku do właściwej aplikacji zmienia jej dane. Na krótkich ekranach, przy mocno powiększonej czcionce i w podglądzie etapu pozostają dotychczasowe kontrolki.
5. Otwórz **Statystyki**. Na pustym rejestrze wybierz „Pokaż dane przykładowe”. Przełącz piętro, dotknij podłogi i wybierz kategorię na wykresie. Sprawdź przejścia między pokojami strzałkami, gestem i z listy. Dane przykładowe są oddzielone od rejestru.
6. W menu statystyk można wrócić do widoków „Koło” i „Lista”, dopasować kadr oraz zamknąć statystyki. Model jest domyślny tylko bez zapisanego wyboru. Na rzucie piętra widać kwoty, a małe lub puste pokoje mają kropki, jeśli jest na nie miejsce. Wykres leży obok całego domu albo na podłodze wybranego pokoju. Przy zmianie pokoju pozostaje aktywny mechanizm przelotu kamery bez powtarzania rozbiórki dachu.

## Renderowanie i prywatność

- Przeliczenie położenia światła wykorzystuje wierzchołki szyb z zaakceptowanej sceny. Jeden otwór z kilkoma szybami ma jedno źródło. Sąsiednie źródła są ograniczone przestrzennie. Widoczność okna zależy od aktualnego etapu i warstw. Maksymalnie sześć lokalnych świateł działa bez dodatkowych map cieni. Po zmianie sceny renderer usuwa pozostałe źródła.
- To przybliżony efekt. Kierunek na zewnątrz jest wyznaczany względem środka bryły, co może dać błędny wynik przy wnękach i dziedzińcach. Lampy bez cieni mogą prześwitywać przez cienkie powierzchnie. Opady są lekką warstwą graficzną pod kontrolkami. Model nie symuluje gromadzenia śniegu ani spływu wody.
- Użytkownik może pozostać przy sterowaniu ręcznym bez sieci. „Telefon” bez stacji używa lokalnego zegara i umownych godzin. Po wybraniu stacji działa przybliżenie wysokości słońca dla miejsca obserwacji.
- Przycisk „W pobliżu” może wywołać systemowe pytanie o lokalizację przybliżoną. Kod wybiera jedną z 15 stacji w Polsce w odległości do 100 km. Przechowuje kod wybranej stacji i preferencje. Nie zapisuje współrzędnych telefonu. Do [NOAA](https://tgftp.nws.noaa.gov/data/observations/metar/stations/) trafia żądanie pliku z kodem stacji. Telefon nie odczytuje widżetu Samsunga. Rzeczywista pogoda na działce może się różnić od odczytu lotniskowego.
- Ustawiona stacja jest odświeżana w aktywnym widoku kinowym co około 20 minut, a w razie braku odczytu kolejna próba następuje po około 5 minutach. Komunikaty starsze niż dwie godziny są odrzucane. Prognozy i uwagi nie są odczytywane jako obecna pogoda. Przy braku odczytu widać komunikat w panelu i neutralne zachmurzenie.

## Weryfikacja

- Gradle 8.14.3, JDK 21, wersja 1399. Z 733 przypadków w 86 zestawach przeszło 730. Pominięto 3 zadania przygotowujące dodatkowe raporty, które wymagają osobnego katalogu lub scen testowych. Brak błędów. Testy obejmują m.in. oba tryby jakości HDR, rozpoznawanie warunków, zasięg stacji, sezonowość światła, kontrast, kadrowanie i ograniczenie liczby lamp.
- Kompilacja testów Androida oraz lint zakończone. Lint zgłosił 0 błędów i 13 wcześniejszych ostrzeżeń dotyczących m.in. ikon, manifestu i języka.
- Sprawdzono pobranie komunikatu Warszawa-Okęcie i odczyt przez skompilowany parser Kotlin. Rozpoznał mgłę, pomijając część prognozy. Dane o lokalizacji w testach obliczeniowych są syntetyczne.
- Zmiana założeń testowych odpowiada dwóm decyzjom projektu. Test manifestu źródłowego wymaga teraz dokładnie dostępu do sieci i przybliżonej lokalizacji. Manifest wynikowy zawiera też wewnętrzne uprawnienie do odbiorników aplikacji dodane przez AndroidX. Test układu domyślnego oczekuje modelu przy braku ustawienia i nadal sprawdza zachowanie wszystkich zapisanych wyborów.
- Zbudowano cztery podpisane warianty poleceniem `gradle previewApks -PpreviewVersionCode=1399`. Zweryfikowano podpisy wszystkich wariantów. Dla ARM64 sprawdzono pakiet, wersję, architekturę, skrót pobranego pliku i zgodność podpisu z 1398. Wszystkie 37 plików w `assets/` i `lib/` są identyczne z wersją 1398, w tym modele, OCR i lokalny analizator.
- Kompilacja testów urządzeniowych nie oznacza ich wykonania. Emulator `emulator-5570` nie był dostępny. Brakuje weryfikacji na żywo na Androidzie, w tym działania uprawnień, płynności przejść, temperatury, zużycia energii i zasięgu poświaty na S25 Ultra. Zdjęcia prototypu WebGL nie dokumentują wyglądu natywnej aplikacji.

Status zakresu to wersja do oceny na urządzeniu. Akceptacja produktu i pomiary wydajności pozostają otwarte.


## Identyfikacja wersji

| Pole | Wartość |
| --- | --- |
| Pakiet | `com.buildplan.preview` |
| Wersja | `0.1399.0-owner`, kod 1399 |
| APK ARM64 | 54 099 744 B |
| SHA-256 APK ARM64 | `3952e06aa6d13c8cf1b6f9ef3989bf0c743b30307708a258dbf02d5f70db135a` |
| SHA-256 certyfikatu | `6e48fac4afaa3d70e70de5bc608aa4c4194206a9e6bc993dab56382b921ca0da` |
| SHA-256 zestawienia plików assets i lib | `d426e9796658c09f6035e9ebaab67e4c9f6327fb48e60fda4976416758433bd6` |
