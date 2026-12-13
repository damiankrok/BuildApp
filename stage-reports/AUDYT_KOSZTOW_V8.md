# Koszty i statystyki w BuildApp v8

13 grudnia 2026 · Android · gałąź `codex/statystyki-przekroj` · punkt wyjścia `557a147`

Audyt objął drogę od ekranu domu przez dodanie i wyszukanie kosztu po edycję faktury z wykresu. Sprawdziłem kod interfejsu Compose, model pieniędzy i podziałów, zapis na telefonie oraz powiązanie kosztów z planem. Weryfikacja obejmuje logikę na JVM i zbudowany pakiet. Ocena wyglądu na urządzeniu pozostaje otwarta.

## Najważniejsze ustalenia i wprowadzone zmiany

| Priorytet | Co mogło pójść źle | Jak działa v8 |
|---|---|---|
| Wysoki | Wklejenie `1.234,56` dawało `1,23`. Znak minus lub nadmiarowe cyfry mogły zniknąć. | Poprawny polski zapis daje 1 234,56 zł. Wartość ujemna, niejednoznaczna lub z nadmiarem miejsc po przecinku zostaje widoczna do poprawy i blokuje zapis. |
| Wysoki | Dotknięcie tła zamykało zmieniony formularz. Kosz można było nacisnąć przypadkiem. | Wstecz, tło i anulowanie wymagają potwierdzenia po zmianach. Usuwanie pokazuje nazwę i kwotę. Po zapisie nadal można cofnąć ostatnią operację. |
| Wysoki | Potwierdzenie mogło wyprzedzić zapis na dysku. Błąd po cofnięciu lub dodaniu kategorii mógł nie dotrzeć do właściciela. | Potwierdzenie pojawia się po udanym zapisie. Po błędzie komunikat pozostaje z przyciskiem „Ponów zapis”. Próba ponawia zapis bieżącej księgi bez dopisywania drugiego kosztu. Odrzucona zmiana nie zamyka edytora. |
| Wysoki | Suma domu i sumy pięter mogły wyglądać na sprzeczne. Wspólna faktura mogła mylić podczas edycji. | „Miejsca” rozdzielają piętra, koszty ogólne, teren i pozycje poza obecnym planem. Na piętrze widać pokoje i wydatki całej kondygnacji. Każdy szczegół pokazuje liczbę wpisów, sumę wybranych udziałów oraz pełną kwotę dzielonej faktury. |
| Średni | Etap był ukryty, a wyłączenie zapisu nie zawsze miało widoczne wyjaśnienie. | Etap widać przy kategorii. Można wskazać inny, pozostawić „Bez etapu” lub przywrócić sugestię kategorii. Przyciski pozostają pod formularzem, obok pojawia się informacja o brakach. |
| Średni | Dokładne kwoty podziału były dostępne tylko w czytniku ekranu. | Suwak i widoczne kwoty przy nazwach pokoi korzystają z jednego obliczenia. Procenty zostają na rzucie. Własne nazwy pomieszczeń pojawiają się także w formularzu i na liście. |
| Średni | Znalezienie wpisu po kilku miesiącach wymagało przewijania. | Lista umożliwia wyszukiwanie kilkoma słowami bez polskich znaków m.in. po nazwie, dacie, notatce, kategorii i miejscu. Nagłówek pokazuje sumę wyników. Starsze wpisy pokazują rok. |
| Średni | Powrót do dodawania z wykresu wymagał odtworzenia kontekstu. | „+” przyjmuje wybrane piętro lub pokój i aktywny filtr. „Rodzaje” rozdzielają m.in. materiał, usługę i robociznę. W danych przykładowych dodawanie i edycja są wyłączone, a „Moje koszty” przywraca właściwą księgę. |

## Zasady rozliczenia

Faktura na 100,01 zł dzielona po połowie daje 50,01 zł pierwszemu pokojowi i 50 zł drugiemu. Gdy oba leżą na parterze, w zestawieniu parteru pojawi się jeden wpis za 100,01 zł. Koszt ogólny domu nie rozkłada się automatycznie na piętra. Analogicznie koszt ogólny piętra nie podwyższa kwot konkretnych pokoi. Zmiana kwoty z poziomu pokoju dotyczy całej faktury.

Projekt liczymy osobno. Stan surowy otwarty obejmuje fundamenty, ściany, strop i dach. Zamknięty zawiera już stan otwarty oraz stolarkę. Zmieniłem mylący nagłówek „Koszty narastająco”. Przy edycji aplikacja zachowuje zapisany etap, ponieważ dotychczasowe dane nie rozróżniają sugestii od świadomego wyboru. Format księgi pozostał bez zmian.

## Sprawdzenie

- Z 700 testów JVM przeszło 697, w tym 55 w klasach Cost*. Trzy zadania pominięto (sceny zewnętrzne, podglądy wyglądu i arkusze porównawcze). Zero błędów. Kompilacja APK i weryfikacja podpisu zakończyły się powodzeniem.
- Dodatkowo 10 000 losowych podziałów od 1 do 23 udziałów, kwoty do granicy typu Long. Wszystkie wyniki zgodne z niezależnym wyliczeniem na BigInteger z uwzględnieniem kolejności przy remisie. Dzielenie przed mnożeniem usuwa ryzyko przepełnienia pośredniego. Aplikacja odrzuca też przekroczenie zakresu sumy księgi.
- Pomiar na JVM dla 2 000 sztucznych kosztów, po 500 ogólnych, piętra, terenu i podzielonych między dwa brakujące pokoje. Mediana czasu CPU wątku z 15 prób po 5 rozgrzewkach wyniosła 4,469 ms dla statystyk świeżej księgi, 0,279 ms dla 500 wpisów piętra, 21,416 ms dla utworzenia indeksu z pierwszym wyszukaniem i 0,427 ms dla kolejnego wyszukania. Indeks powstaje poza wątkiem interfejsu. Pomiar nie obejmuje rysowania ekranu ani zapisu na telefonie.
- Pakiet testowy `com.buildplan.preview.visualglass`, `0.8.0-owner`, kod 8, ARM64. Podpis aktualizacji zgodny z v7. Wszystkie 19 plików w `assets/` ma identyczną zawartość jak w v7. Wariant testowy pomija lokalny analizator.
- SHA-256 APK `cbe5d03b1b46c33f736e65c6bcf5f4d1001ef9c2996a96388ec3e1e2ab215547`.
- SHA-256 certyfikatu `6e48fac4afaa3d70e70de5bc608aa4c4194206a9e6bc993dab56382b921ca0da`.

## Co jeszcze wymaga sprawdzenia

Brak działającego urządzenia Android z akceleracją w tym środowisku. Przed akceptacją wizualną na telefonie warto wykonać poniższe próby.

1. Na małym ekranie i przy powiększonej czcionce otworzyć klawiaturę, wkleić kwotę, rozwinąć etap i sprawdzić dostęp do „Zapisz”. Obrócić telefon i dotknąć tła po zmianie.
2. Podzielić 100,01 zł na dwa pokoje. Sprawdzić sumy pokoju, piętra i domu, zmienić kwotę z pokoju, cofnąć i ponownie uruchomić aplikację.
3. Ze statystyk parteru otworzyć „Rodzaje”, wybrać robociznę i nacisnąć „+”. Sprawdzić miejsce i rodzaj. Na liście wyszukać fragment nazwy bez polskich znaków.
4. Na testowym urządzeniu zasymulować brak miejsca, zwolnić je i ponowić zapis. Do udanej próby zmiany są w pamięci. Zamknięcie procesu lub przełączenie domu przed ponowieniem może je utracić. Trwałe przechowywanie niezapisanych szkiców pozostaje kolejnym zadaniem.
