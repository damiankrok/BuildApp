# BuildApp v10 · audyt Androida

14 grudnia 2026 · gałąź `codex/statystyki-przekroj` · punkt wyjścia [v9, 11f720e](https://github.com/damiankrok/BuildApp/commit/11f720ec453efdf5b25f5b1ba7721d084ea3677d)

Dom pozostaje głównym ekranem. Właściciel może zobaczyć, na jakim etapie jest budowa, przejść do kosztów konkretnego pomieszczenia i wrócić do wcześniejszego kadru. Te założenia wynikają z [opisu produktu](../apps/android/PRODUCT.md), [zasad wyglądu](../apps/android/DESIGN.md), [specyfikacji](../APP_SPEC.md) i [planu rozwoju](../docs/MASTER_PLAN.md).

Najważniejsze poprawki dotyczą ruchu domu pod palcami, zapisu postępu oraz czytelności wydatków. Pozostały trzy widoki statystyk, dotychczasowe modele, rozbiórka dachu, efekty oświetlenia i szkło na GPU. Zmiany nie wymagają migracji danych.

## Ruch kamery i koszt wyświetlania

| Obserwacja | Zmiana | Jak sprawdzono |
| --- | --- | --- |
| Po otwarciu panelu przesunięcie modelu i powiększenie korzystały z innej skali. | Oba gesty uwzględniają obszar pozostawiony przez interfejs. | W symulacji ekranu 1080 × 2340 px z panelami zajmującymi 420 i 920 px wcześniejszy wzór dawał ok. 43 px ruchu dla 100 px gestu. Test po zmianie potwierdza 100 px w poziomie i −85 px w pionie razem z powiększeniem, z tolerancją 0,001 px. Sprawdzono dwie projekcje i trzy układy ekranu. |
| Otwarcie wpisów i ponowny pomiar panelu potrafiły wycofać ręczne przybliżenie. | Panel zachowuje wysokość po przejściu do wpisów. Ręczny kadr pozostaje do następnego wyboru lub dopasowania. Trwający przejazd zmienia cel od aktualnej pozycji. | Test zmiany obszaru po ręcznym przesunięciu i powiększeniu oraz ponownego dopasowania. |
| Po zaokrągleniu odstępu każdej klatki w dół symulowana sekunda przy 60 i 120 Hz trwała dla animacji 960 ms. | Czas kolejnych klatek jest liczony z pełnych znaczników. Wznowienie zeruje poprzednią próbkę. | Test daje 1000 ms dla 30, 60, 90, 120 i 144 Hz. To poprawność zegara animacji. Nie mierzono liczby klatek na telefonie. |
| Etykiety mogły wyprzedzać dom przy pominięciu klatki. | Pozycja kamery dla nakładek jest publikowana po przyjęciu klatki przez Filament. Zmiana widoczności sceny od razu aktualizuje otoczenie. | Przegląd kodu i kompilacja. Synchronizacja wyświetlania na GPU wymaga telefonu. |
| Otwarte okno wymuszało tworzenie nowych kolekcji przy kolejnych odświeżeniach. Na początku sesji powstawał też nieużywany rysunek domu. | Po zatrzymaniu skrzydła aplikacja korzysta z ostatnich wartości. Zmiana otwarcia lub domu unieważnia wynik. Usunięto wstępne rysowanie szkicu. Przy ograniczonym ruchu znak ładowania nie odlicza kolejnych klatek. | Test otwarcia, ponownego użycia wyniku oraz zamknięcia na modelu Marcówki. |

## Statystyki i koszty

Poniżej po lewej jest wersja 9, po prawej wersja 10. W obu przypadkach szerokość wynosi 360 dp, a rozmiar tekstu 130%. Nazwa otwartej strefy dziennej i pełna kwota mieszczą się dzięki oddzielnym wierszom. Na piętrze widać, ile z sumy stanowią koszty wspólne. To część łącznej kwoty, więc dodawanie jej ponownie zawyżyłoby wynik.

![Porównanie nazwy pokoju i kwoty na małym ekranie](artifacts/audyt-v10/porownanie.jpg)

Przycisk statystyk ma własną ikonę koła. Na wąskim ekranie znika jego podpis, a etykieta pozostaje dostępna dla czytnika ekranu. Licznik wydatków i przycisk dzielą jeden rząd. Wpisy na liście mają do dwóch wierszy na nazwę, a kategoria identyczna z nazwą nie powtarza się.

![Edycja kosztu w v9, w v10 i z kwotą ponad milion złotych w v10](artifacts/audyt-v10/koszty.jpg)

W formularzu widać dawną kolizję daty ze słowem „brutto”, ten sam wpis po zmianie oraz test dłuższej kwoty. Aplikacja mierzy dostępne miejsce po wyświetleniu daty i rezerwuje szerokość dla waluty. Gdy brakuje miejsca, ukrywa pomocnicze „brutto”. Wszystkie wartości pozostają kwotami brutto. Wyliczenia nadal korzystają z groszy.

Sortowanie i sumowanie wczytywanej księgi, wyszukiwanie i obliczanie sumy wyników odbywają się poza głównym wątkiem. Wpisy oraz ich suma pojawiają się razem. Wyszukiwanie rozpoznaje także skopiowaną polską kwotę ze spacjami, groszami i symbolem zł.

## Etapy i bezpieczny zapis

![Przejście ze Stolarki do Instalacji elektrycznej](artifacts/audyt-v10/etapy.jpg)

- „Zakończ i zacznij” sprawdza poprzedni i następny etap. Obie zmiany są zapisywane razem. Nowy etap rozwija się po udanym zapisie, jeżeli użytkownik nadal ogląda poprzedni.
- Odczyt i zapis postępu działają poza głównym wątkiem. Podgląd wcześniejszego etapu może pozostać otwarty podczas zapisu. Wczytywanie domu czeka na właściwą historię budowy. Opóźniony odczyt z wcześniej otwartego domu nie zastąpi aktualnego.
- Przed zastąpieniem istniejących danych aplikacja weryfikuje nagłówek, wersję i identyfikator domu. Błąd odczytu lub brak możliwości odłożenia kopii blokuje nadpisanie. Przy niedostępnej księdze użytkownik widzi „Sprawdź koszty”. Przy częściowym odczycie widzi informację, czego dotyczy suma.

## Weryfikacja

| Sprawdzenie | Wynik |
| --- | --- |
| Testy JVM z repozytorium | 717 z 717 zaliczonych, 0 pominiętych po podaniu plików scen i katalogu na podglądy. |
| Dodatkowe przebiegi Robolectric | 6 z 6. Statystyki w 412 × 892 dp, 360 × 720 dp, 360 × 720 dp przy 130% oraz 844 × 390 dp. Dwa przebiegi edycji kosztów i etapów, ze standardowym i powiększonym tekstem. |
| Interakcje w statystykach | Zmiana trybu bez utraty pokoju, strzałki, gest po nagłówku, dotknięcie wycinka, wejście do wpisów, wybór innego pokoju i powrót na piętro. |
| Android Lint | Z 3 błędów i 51 ostrzeżeń do 0 błędów i 44 ostrzeżeń. 30 dotyczy wersji bibliotek i narzędzi. Pozostałe obejmują ikony, manifest i zasoby. Bez wyciszania reguł i dużej zmiany wersji zależności. |
| Kompilacja | `compileDebugAndroidTestKotlin`, `testDebugUnitTest`, `assembleDebug` i `lintDebug` zakończone powodzeniem. |
| Pliki z danymi | Sprawdzono m.in. obcy identyfikator domu, niepoprawny JSON, katalog w miejscu pliku, odmowę nieaktualnego polecenia i ponowne otwarcie po zmianie etapu. |

Dodatkowe podglądy uruchomiono tymczasowym skryptem Gradle z Robolectric 4.14.1. Aplikacja nie otrzymała nowej zależności. Nowe testy jednostkowe znajdują się w [katalogu testów Androida](../apps/android/app/src/test/java/com/buildplan/preview).

### Co wynika z testów sześciu domów

Wszystkie sześć modeli z APK zachowało kolejność budowy. Każdy kolejny etap obejmuje elementy z poprzednich. Ostatni etap razem z elementami bez przypisania obejmuje cały dom. W tym pojedynczym przebiegu na maszynie testowej średni czas wyznaczenia widoczności na krok wyniósł od 0,013 do 0,041 ms w zależności od projektu. Pomiar obejmuje wyłącznie logikę wyboru elementów. [Wyniki dla każdego modelu](artifacts/audyt-v10/stage-projection-evidence.json)

Dla Marcówek wbudowanych w APK test geometrii wykazał 16 980 trójkątów w trybie Model oraz 41 748 w trybach Kinowym i Baśniowym po doliczeniu pokrycia dachu. Podglądy 13 stylów powstały w programowym rendererze testowym. Liczba trójkątów nie przesądza o wydajności GPU. Na słabszym telefonie priorytetem pomiarów są obrót z otwartym szkłem, przejazd nad dach i pierwsze przełączenie na oświetlenie HDR. [Dane o geometrii i stylach](artifacts/audyt-v10/presentation-evidence.json)

### Powtórzenie kontroli w repozytorium

Po przygotowaniu SDK i JDK w katalogu `apps/android` można wykonać poniższe polecenia. Testy tworzące podglądy używają dodatkowych zmiennych środowiskowych.

```bash
./gradlew -PvisualReview=glass -PpreviewVersionCode=10 -PlocalAnalyzer=false \
  :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:lintDebug
export BUILDPLAN_STAGE_SCENES="$(find "$PWD/app/build/generated/assets/shipShowcaseScenes/scenes" -name '*.scene.json' | sort | paste -sd, -)"
export BUILDPLAN_STAGE_EVIDENCE_OUT="$PWD/app/build/audit-v10"
export BUILDAPP_PRESENTATION_EVIDENCE_DIR="$BUILDPLAN_STAGE_EVIDENCE_OUT"
export BUILDAPP_PRESENTATION_EXTRA_SCENES="marcowki-apk=$PWD/app/build/generated/assets/shipShowcaseScenes/scenes/marcowki-c-v35501.scene.json"
./gradlew -PvisualReview=glass -PpreviewVersionCode=10 -PlocalAnalyzer=false :app:testDebugUnitTest --rerun
```

## Instalacja i sprawdzenie na telefonie

APK testowe ARM64 `BuildApp-audyt-v10.apk` ma numer 10, wersję `0.10.0-owner`, identyfikator `com.buildplan.preview.visualglass` i ten sam podpis co v9. Obie wersje korzystają z wariantu testowego bez wbudowanego analizatora. Wszystkie 19 plików w `assets/` ma identyczną zawartość jak w v9. Archiwum i podpis APK przeszły weryfikację.

- Rozmiar pliku wynosi 16 005 376 bajtów.
- SHA-256 APK `474991c33537951fed4fe226752f76344301e93fb5ca659bb2ced089591c6e27`
- SHA-256 certyfikatu `6e48fac4afaa3d70e70de5bc608aa4c4194206a9e6bc993dab56382b921ca0da`

Zainstaluj jako aktualizację v9. Zachowaj poprzednią instalację i jej dane. Jeśli Android zgłosi konflikt podpisów, przerwij instalację.

1. Porównaj kwotę i etap przed aktualizacją i po niej. Na testowym domu dodaj koszt z groszami, zamknij aplikację i sprawdź wynik po ponownym otwarciu.
2. Przy otwartym „+” obróć dom. Sprawdź płynność tła pod szkłem i czy przyciski pozostają czytelne nad jasnym niebem i ciemnym dachem.
3. W statystykach wybierz parter, pokój i „Koło”. Przybliż, przesuń dwoma palcami, wejdź w wycinek, po czym wróć. Porównaj kadr. Zmień pokój gestem na nagłówku i z listy.
4. Na testowym domu zakończ etap i zacznij kolejny. Przewiń oś do fundamentów i wróć do „Teraz”. Podgląd nie powinien zmienić postępu.
5. Sprawdź tryby Kinowy i Baśniowy oraz wznowienie z tła. Na słabszym urządzeniu warto porównać czasy klatek w tych samych scenach z wersją 9.

**Granice weryfikacji.** Testy urządzeniowe zostały skompilowane. W tym środowisku nie było fizycznego telefonu ani akcelerowanego emulatora. Nie potwierdzono instalacji na urządzeniu, zużycia baterii, zachowania pamięci przy braku miejsca ani płynności szkła, cieni i animacji Filament na S25 Ultra. Podglądy interfejsu pochodzą z Compose w Robolectric na API 35. Zawierają przykładowe dane i uproszczony rzut wyliczony z geometrii Marcówek. Przedstawiają układ, a jakość oświetlenia i materiałów zależy od renderowania na telefonie.
