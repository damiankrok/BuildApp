# Marcówki · Android 1405

**Plik na S25 Ultra to BuildApp-1405-arm64.apk, wersja 0.1405.0-owner.** Prace dotyczyły ekranu domu, oświetlenia, granic działki i kosztów. Analizator działa tak jak w 1404.

## Gdzie teraz są ustawienia

| Cel | Miejsce |
| --- | --- |
| Zmiana stylu całej sceny | Logo domu → Wygląd modelu → Dom, Bryła albo Techniczne |
| Pełne lub lżejsze efekty HDR | Wygląd modelu → Dom → Kinowy, dalej ustawienia efektów w tej samej szufladzie |
| Zmiana domu, źródło, analizator | Logo domu. W trybie gościa dotknięcie logo otwiera sam wygląd |
| Kondygnacja, dach, kąt kamery, wejście do pokoju | Dolny przycisk Widok. Przekrój jest dostępny, jeżeli daje inny widok niż sam parter |
| Szczegóły jednej części | Dotknięcie elementu modelu i otwarcie jego szczegółów |
| Działka, obwody światła, szkło, ruch i siatka | Trzy kropki |

Skrócona lista czterech stylów i druga lista w menu ustąpiły miejsca jednej szufladzie z 13 stylami. Na wysokim ekranie zajmuje 55% dostępnej wysokości. Zmiany widać od razu nad panelem. Mniej przyciemnione tło ułatwia porównanie jasności. Biały napis z cieniem obok logo pozostaje taki sam po obrocie z jasnego nieba na ciemny dach. Usunięto „Wszystkie narzędzia” i listę skoków do pojedynczych elementów. Dostępny pozostaje zoom przez gest lub akcję dostępności widoku 3D.

## Co powodowało artefakty oświetlenia

- **Kinkiet.** Światło było prawie stałe blisko oprawy, a pas nad filarem pomijał obliczenie. Teraz oba fragmenty korzystają z jednego stożka na płaszczyźnie elewacji. Dolna wiązka ma mniejszą moc. Jasność maleje z kwadratem odległości, z dodatkowym miękkim wygaszeniem na końcu. Tylna strona i powierzchnie odsunięte od miejsca montażu nie dostają tego światła.
- **Garaż po zmroku.** Dawna mapa pokoju nie znała wysokości lokalnego stropu. Do jej kanału alfa trafia teraz wysokość spodu płaskiej połaci z pominięciem attyki i daszku. Światło wnętrza wygasa pod stropem. Maska pokoju ogranicza przenikanie przy interpolacji na granicy ściany. Poświata przy oknach jest słabsza i wygasa przed następną kondygnacją.
- **Garaż w dzień.** Przy połączeniu kondygnacji był niewielki uskok lica tynku. Korekta dotyczy wspólnej płaszczyzny przy płaskim dachu dla ścian o tym samym wykończeniu i uskoku od 2 do 45 mm. Zmienia jedynie wierzchołki do wyświetlenia. Pomiary, model źródłowy i wnętrze pozostają bez zmian.
- **Lampy zewnętrzne.** Reflektory bez cieni mają osobny kanał odbiorców na zewnątrz. Zwykłe ściany i pomieszczenia nie otrzymują już nieprzesłoniętego światła tych reflektorów. Kierunkowe oświetlenie elewacji nadal korzysta z mapy i obliczeń w materiale.

Koszt po stronie grafiki to kilka dodatkowych operacji w materiale. Wysokość stropu wykorzystuje istniejącą teksturę RGBA. Nie dodano kolejnej tekstury, zrzutów obrazu ani lampy na każdy fragment ściany. Granice stropów są przybliżone prostokątami części dachu. Ukośne lub wklęsłe rzuty i niespójne dane o pokojach nadal wymagają oceny wzrokowej.

### Kontrola fragmentu shadera

Test z użyciem Mesa llvmpipe wykonał kod GLSL z materiału na płaszczyźnie z ustaloną normalną i kontrolowanymi próbkami mapy pokoju. Liczby są wartościami składowej koloru od 0 do 255 przed końcowym przetwarzaniem obrazu. Nie są pomiarem w luksach.

| Odległość od środka lampy | 25 cm | 50 cm | 75 cm | 100 cm | 125 cm | 150 cm |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| W dół | 127 | 98 | 65 | 42 | 13 | 0 |
| W górę | 170 | 130 | 87 | 57 | 23 | 1 |

Próbki tuż pod stykiem, na styku i tuż powyżej dały 81, 81, 81. Na odwrocie ściany i poza zasięgiem w głąb było 0. Przy suficie wartość spadła ze 165 przez 96 i 10 do 0, nad sufitem pozostała zerowa. Dodatkowy test Filament z backendem NOOP potwierdził obecność parametrów materiałów. Pełny obraz z telefonu pozostaje do sprawdzenia.

## Działka

1. W menu „Działka i ogrodzenie” dotknij wybranej krawędzi rzutu. Odległość liczona jest od skrajnego lica zewnętrznej ściany parteru. Dostępne są 0, 0,5, 1 i 3 m, przeciąganie co 10 cm i korekty co 0,5 m.
2. Przy 0 m złoty odcinek na rzucie pokazuje, gdzie ściana zastąpi ogrodzenie. Przęsła dochodzą do jej narożników. Wnęki zachowują ogrodzenie. Przy cofniętym garażu skrzydło może współdzielić słupek z narożnikiem filara. Kierunek ruchu zależy od wolnego miejsca.
3. Zatwierdź i otwórz ustawienia ponownie. Zapis przechowuje wszystkie cztery krawędzie. Szerokość, głębokość i pole dotyczą linii słupków, bez dekoracyjnego paska trawy. Ręczna zmiana odległości dla koła przełącza na kształt własny.

Granice są poglądowe. Funkcja wymaga rozpoznanych ścian parteru do kotwienia. Przy braku ścian punktem odniesienia jest obrys całej sceny. Brama wymaga rozpoznanego wjazdu i miejsca na tor. Przy bardzo ciasnej działce ruch skrzydła może być krótszy.

## Audyt kosztów

Trzy niezależne przeglądy objęły rachunki, klasyfikację i ergonomię formularza. Decyzje oparto na kodzie, danych testowych i dotychczasowych ekranach. Badanie z użytkownikami pozostaje otwarte.

| Obszar | Co przeszkadzało | Zmiana |
| --- | --- | --- |
| Równy podział | Zaokrąglenie procentów przed podziałem pieniędzy przesuwało kilka złotych przy większej fakturze | Podział w groszach. Reszta trafia po groszu do pierwszych pokoi w kolejności wyboru |
| Edycja | Po połączeniu dawnych pokoi w jeden obrys zmiana daty mogła przenieść ostatni grosz do innego pokoju | Najpierw rozdzielamy pierwotny rachunek, potem sumujemy części. Edycja samej notatki zachowuje powiązania |
| Statystyki | Wybrany pokój mógł przesłonić filtr piętra | Oba warunki obowiązują równocześnie, z obsługą identyfikatorów poziomów modelu |
| Wklejanie kwot | Tekst z niewłaściwą walutą albo źle rozstawionymi spacjami mógł zmienić znaczenie kwoty lub ilości | Walidacja waluty, grup cyfr i przepełnienia. Ilość opisuje zakup. Wpisywana kwota brutto jest sumą całego rachunku |
| Zapis | Jeden wadliwy wpis mógł ukryć poprawne pozycje | Odczyt osobno dla każdego wpisu w poprawnym pliku. Zachowanie kopii przed poprawieniem zapisu. Blokada zapisu przy zmianie pliku od czasu odczytu |
| Formularz | Rodzaj kosztu był trudny do znalezienia. Kategorie, etapy i skróty konkurowały o miejsce | Po wyborze kategorii widać rodzaj i etap z oznaczeniem „auto”. Rozwija się jeden wybór naraz. Kwoty przypisane pokojom widać przed zapisem |

**Przykład.** Równo podzielone 100 000 zł dawało wcześniej 33 340 zł, 33 330 zł i 33 330 zł. Nowy równy podział daje 33 333,34 zł, 33 333,33 zł i 33 333,33 zł. Historyczne wpisy z udziałami procentowymi zachowują swoje kwoty. Żeby zmienić stary podział, trzeba podczas edycji świadomie wybrać podział równy i zapisać.

### Jak czytać klasyfikację

Kategoria określa zakres prac, rodzaj mówi za co płacimy, a etap wskazuje moment budowy. Położenie na planie jest osobnym wyborem. Zachowano 22 wbudowane kategorie, 7 rodzajów i 17 etapów. Wyszukiwarka rozpoznaje też poprzednie określenia, synonimy oraz zapisy bez polskich znaków. Ręczny wybór, także „Bez etapu”, ma pierwszeństwo. Podpowiedzi działają lokalnie i można je zmienić.

| Przykład | Oczekiwane zachowanie |
| --- | --- |
| Brama garażowa i brama wjazdowa | Pierwsza prowadzi do stolarki, druga do ogrodzenia przy wyszukiwaniu kategorii |
| Adaptacja projektu, opłata za pozwolenie, zakup działki | W ramach formalności i projektu otrzymują odpowiednio etap projektu, pozwoleń i zakupu działki |
| Wynajem rusztowania | Przy kategorii sprzętu i narzędzi sugerowany rodzaj to wynajem |
| Robocizna przy ścianach | Pozostaje w kategorii ścian z rodzajem robocizna |
| Dostawa pustaków | Dostawa może być kosztem transportu. Sama kategoria dostaw nie narzuca etapu ścian |

Reguły nie rozpoznają automatycznie każdej pozycji złożonej faktury. Przy mieszanym rachunku użytkownik nadal decyduje, czy rozbić go na kilka wpisów. Podpowiedź nie zmienia zapisanej historii.

## Weryfikacja wydania

- Przegląd geometrii objął 135 scen, po 10 konfiguracji każdej. Cztery kształty, każda krawędź osobno przy ścianie, wszystkie przy ścianie i wszystkie w odległości 1 m dały łącznie 1 350 układów. Sprawdzono zapis i odczyt, słupki na końcach odcinków, brak słupków pośrodku ściany oraz 11 położeń skrzydła w 490 układach z bramą. Żaden wierzchołek skrzydła nie wyszedł poza działkę. Po uwzględnieniu wspólnego słupka przy wnękach liczba układów z bramą wzrosła z 458 do 490. We wszystkich 10 próbach Marcówek zachowany został wjazd.
- Osobny test porównał 50 000 równych i ręcznych podziałów PLN i EUR z obliczeniami na liczbach całkowitych dowolnej precyzji. Losowano od 1 do 50 pokoi, także kwoty mniejsze od liczby pokoi oraz maksymalną kwotę obsługiwaną przez typ Long. Każda suma była dokładna. Różnica każdej części wobec proporcji przed zaokrągleniem była mniejsza niż jeden grosz lub cent.
- Zaktualizowano scenariusze testów urządzeniowych po przeniesieniu ustawień. W tym wydaniu nie uruchamiano ich na telefonie ani emulatorze. Brakuje pomiaru czasu klatki i potwierdzenia wyglądu w pełnym renderze. Nie ma nowych zrzutów urządzenia.
- Wśród 135 scen 53 miały dane pozwalające utworzyć mapy światła pokoi. Sprawdzono 1 058 004 próbki wewnętrzne i 324 990 próbek z poświatą na zewnątrz. Zbiory się nie nakładały. W 22 scenach niższy strop ograniczył łącznie 93 165 próbek. Korekta uskoku dotyczyła dziewięciu ścian w dziewięciu scenach i nie ruszyła pionowej współrzędnej żadnego wierzchołka. To test danych wejściowych shadera, bez oceny końcowej ekspozycji.
- Gradle zakończył kompilację wersji `e7ce70e`, testy JVM, kompilację testów urządzeniowych, Android Lint i przygotowanie pakietu. Przeszło 776 testów, w tym 74 w klasach dotyczących kosztów i 8 w GardenTest. Trzy przypadki do generowania materiałów poglądowych były pominięte. Lint zgłosił 0 błędów i 13 ostrzeżeń dotyczących m.in. ikon, manifestu, orientacji, lokalizacji językowej i reguł kopii danych.
- Wariant ARM64 ma 54 243 072 bajty. Podpis zgadza się z 1404. W porównaniu 38 plików w katalogach assets i lib zmieniły się tylko materiały technical.filamat i pieces.filamat. Kod działki i ścian sprawdzono w DEX. Pełne pobranie z serwera w środowisku dało tę samą sumę SHA-256 co lokalny APK. Serwer obsłużył też żądanie zakresu. Dostęp przez prywatny adres wymaga uwierzytelnienia właściciela.

```text
BuildApp-1405-arm64.apk
f8f6ae33bb48c4479ff2ecc40869429099562160b6fd8a8ff505a9994fb546cf
```

## Próba na telefonie

1. Otwórz Marcówki i wybierz **Dom → Kinowy**. W dzień obejrzyj z boku połączenie białej elewacji i płaskiego dachu garażu. Po zmroku obejrzyj ten sam fragment z otwartą i zamkniętą bramą. Porównaj stan po wyłączeniu samego kinkietu z wyłączeniem wszystkich obwodów zewnętrznych. Nad oknami od strony tarasu sprawdź wygaszenie poświaty.
2. Ustaw jedną granicę na **1 m**, potem na **0 m**. Sprawdź słupek na narożniku. Powtórz od frontu, dotknij bramy i po ponownym otwarciu domu sprawdź wymiary.
3. Na testowym wpisie podziel 100 000 zł po równo na trzy pokoje. Porównaj podgląd z listą i statystykami. Edytuj tylko notatkę, ponownie sprawdź podział, a na końcu usuń testowy wpis.
