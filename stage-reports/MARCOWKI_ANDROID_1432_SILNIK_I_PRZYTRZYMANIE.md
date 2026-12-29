# BuildApp 1432 · Silnik edycji działa, dach na każdym obrysie, słupy łączone z domem, koszt i zdjęcie po przytrzymaniu

OWNER: szkic o nieregularnym kształcie i edycja domu poglądowego kończyły się błędem; „Dodaj dom” ma być jednym szklanym panelem; słup pod kątem ma się dopasować do terenu i połączyć z dachem, ścianą albo innym elementem; dom poglądowy ma się nazywać „Dom w Mystkowie”; nie było wiadomo, jak dodać koszt; ściana po przytrzymaniu ma przyjmować zdjęcie.

## Błąd edycji i szkicu
- Od wersji 1430 Android odmawiał wczytania biblioteki silnika: po zmianie silnika JavaScript brakowało w niej własnego punktu startu. Nie działały więc edycja, szkic i odczyt planu, a najpewniej też analiza linku. Testy tego nie widziały, bo żaden nie wczytywał biblioteki na Androidzie.
- Naprawione i sprawdzone na emulatorze z Androidem 15: szkic z wcięciem i dachem kopertowym buduje dom.
- Szkic i edytor dzieliły jeden proces, a silnik uruchamia się w procesie tylko raz. Teraz każdy ma własny.
- Gdy silnik padnie, aplikacja sama próbuje jeszcze raz. Jeśli to nie pomoże, „Kopiuj opis błędu” kopiuje przyczynę. Nic nie jest wysyłane.

- Znaleziona przy testach i usunięta druga, rzadka awaria: przy starcie widoku 3D krzywa kolorów mogła zostać sprzątnięta z pamięci w trakcie używania. Była też w wydanej 1431. Potwierdza to osobny test (`GradingDeviceTest`): stary sposób wywala aplikację, nowy nie.

## Dach na każdym obrysie
- Kopertowy i dwuspadowy na obrysie z wcięciami i skośnymi bokami. Połacie i kosze wynikają z obrysu.
- W takim domu działa też edycja: rogi, obracanie ścian, kąt dachu. Dach idzie za ścianą.

## Słupy i rama szczytowa
- Rama szczytowa: obie nogi, jedna albo żadna. Stopę nogi można odsunąć w bok do 3 m.
- Słup: „Połączenie u góry” z dachem, ramą, ścianą, belką albo płytą. Aplikacja pokazuje tylko to, co jest w zasięgu i nic nie stoi po drodze. Między słupem a domem powstaje kolanko albo ramię.
- Stopa słupa jest cięta równo z ziemią przy każdym pochyleniu. Połączenie zostaje po przesunięciu słupa i po zmianie dachu.

## „Dodaj dom”
- Bez „Więcej” i bez drugiej strony. Panel z listą domów przechodzi w sposoby dodania domu, na tym samym szkle co „Dodaj koszt”, a dom zostaje w tle.

## Koszt i zdjęcie
- Po przytrzymaniu ściany, dachu lub pokoju na dole panelu zawsze widać „Dodaj koszt” i „Dodaj zdjęcie”.
- Zdjęcie: aparat, galeria albo wklejenie skopiowanego obrazu. Przypięte zdjęcia są na górze panelu, każde z krzyżykiem do usunięcia (z pytaniem).
- Koszt z pokoju jest od razu przypisany do pokoju, koszt ze ściany lub dachu do etapu budowy.
- Przycisk na dolnym pasku zawsze mówi „Dodaj koszt”. Wcześniej przy długiej kwocie zostawał sam plus.

## Dom poglądowy
- Nazywa się „Dom w Mystkowie”. Z pliku domu i z treści aplikacji usunięto nazwę wydawcy, adresy i numery. Koszty, zdjęcia i postępy zapisane przy starej nazwie przechodzą na nową.
- W aplikacji zostały tylko adresy potrzebne do rozpoznania wklejonego linku.
- Kształt domu pozostaje ten sam co wcześniej; zmieniły się nazwa i opis.

## Czego nie ma
- Nogi ramy frontowej stojącej na garażu nie da się odchylić: na drodze jest balkon.
- Okna dachowe na domu o nieregularnym obrysie tylko na połaciach równoległych do osi rzutu.
- Nadal bez pochylonych ścian, zaokrąglonych narożników i obracania ściany, na której wisi balkon.
- Kopia w chmurze i logowanie kontem: osobny etap.

## Sprawdzenie
- Emulator z Androidem 15 (liczony procesorem, bez karty graficznej):
  - szkic z wcięciem i dachem kopertowym zbudowany, pusta aplikacja i pierwszy ekran działają;
  - edytor domu: otwarcie, schowanie, powrót na nowym silniku;
  - ściana: wklejenie zdjęcia, ponowne otwarcie, usunięcie, karta kosztu z etapem;
  - analizator: start, pobranie strony, liczenie i anulowanie. Pełna analiza nie zmieściła się w 20 minutach emulatora, a zatrzymanie w trakcie pobierania trwało dłużej niż limit testu.
- Testy Androida: 1328, 0 błędów, 4 pominięte. Lint: 0 błędów.
- Silnik edycji: 268 testów, 0 błędów, 9 pominiętych. Sprawdzenie typów bez uwag.
- Znane wcześniej i niezmienione: 20 testów architektury, 1 test analizatora.
- Nie sprawdzone na prawdziwym telefonie: płynność, rozmycie szkła, wygląd 3D.
