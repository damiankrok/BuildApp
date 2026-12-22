# BuildApp 1413 · Panel logo, ukryty tryb i koszt trybu kinowego

## Zgłoszony błąd

Po rozwijaniu listy domów z logo czasem wysuwał się stary dolny arkusz „Wygląd modelu”, znikała kwota i „+”, zostawały same etapy. Pomagało tylko wyczyszczenie danych aplikacji.

**Przyczyna:** dłuższe przytrzymanie logo przełączało ukryty tryb gościa (z grudniowej prośby o wersję „tylko Marcówki”) i zapisywało go w `guestModeV2`. W tym trybie logo otwierało arkusz wyglądów, a `costsShown` było fałszywe. Jedyną drogą powrotu było ponowne przytrzymanie logo, o czym nic nie mówiło.

**Poprawka:** tryb usunięty. Zapis `guestModeV2` jest kasowany przy starcie, więc zablokowany telefon wraca do normy po aktualizacji, bez czyszczenia danych. Długie przytrzymanie logo działa jak zwykłe dotknięcie.

## Panele

- „Wygląd modelu” to strona tego samego panelu, który rozwija się z logo (`Sheet.TOOLS`), z powrotem do listy domów. Osobny arkusz `LooksSheet` usunięty. Na czas wyboru wyglądu dom jest kadrowany pod panelem.
- Panel wyrasta z logo: zmienia się prostokąt szkła (`morphRect`), treść mierzona raz, sprężyna odwracalna w połowie ruchu. Strony zmieniają się z animacją wysokości.
- Zapisany stan `MENU` nie pokazuje już dolnego arkusza podczas ładowania domu. Arkusz zostaje tylko dla domu, którego nie udało się wczytać.
- Statystyki zamykają się z powrotem do kwoty; wcześniej znikały w jednej klatce.
- Dolny panel przy otwieraniu szczegółów i pogody znika i wraca płynnie; wcześniej w jednej klatce.
- Podstrona świateł w menu ⋮ przechodzi z animacją wysokości.

## Wydajność

| Zmiana | Skutek |
| --- | --- |
| APK nie jest już `debuggable` (`-PpreviewDebuggable=true` przywraca) | Android nie kompiluje z wyprzedzeniem aplikacji debuggable; wszystkie wcześniejsze wydania takie były |
| `RenderBudget`: stały limit 2,6 mln pikseli w spoczynku, w ruchu do 2,0 mln i niżej według pomiaru GPU w Filamencie (podłoga 0,6 na oś) | Dla okna 1440 × 3120 w spoczynku 42 % mniej pikseli, w ruchu co najmniej 55 %; okno 1080 × 2340 stoi w pełnej rozdzielczości |
| Dym nie wymusza własnych klatek w trybie kinowym | W bezruchu najwyżej około 30 klatek/s zamiast do 60 |
| Niebo, odbicia i chmury liczone w tle przed włączeniem trybu | Przełączenie nie liczy ich na wątku interfejsu |
| Usunięte pierwsze z dwóch nakładań materiałów przy wczytaniu domu | Kandydat na przyczynę ANR z 1411 |

Liczby pikseli są wyliczone, nie zmierzone na telefonie.

## Ryzyko i braki

- Czas klatki na S25 Ultra nie był mierzony. ANR-ów z 1411 nie można uznać za rozwiązane bez telefonu.
- Przejście ruch → spoczynek zmienia rozdzielczość obrazu 3D po 160 ms; na ekranie o dużej gęstości nie powinno być widoczne, do sprawdzenia.
- `run-as` nie działa na APK bez `debuggable`.

## Sprawdzenie

- 820 testów JVM: 817 przeszło, 3 pominięte, 0 błędów. Lint 0 błędów. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Emulator Android 10 (bez akceleracji): z ręcznie wpisanym `guestModeV2=true` wersja 1413 startuje z kosztami, zapis znika. Przytrzymanie logo otwiera listę domów. Wygląd modelu, powrót do listy, zamknięcie i statystyki przechodzą.
- Na tym emulatorze okno czasem przestaje się odświeżać po zamknięciu statystyk (`OpenGLRenderer: reserveNext failed`). Tak samo zachowuje się 1412, więc to nie skutek tego wydania; na telefonie niesprawdzone.
- Płynności animacji w trakcie ruchu nie dało się ocenić na emulatorze.
