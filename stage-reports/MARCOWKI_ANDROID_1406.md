# Marcówki · Android 1406

Kod aplikacji w rewizji `9f6a62a`. Pakiet podglądowy ARM64 do aktualizacji wersji 1405.

## Jak sprawdzić zmiany

1. Wybierz Marcówki, wygląd Kinowy i „Żywy dom”. Oddal kamerę i zniż ją do poziomu zbliżonego do ogrodzenia. Pod trawnikiem widać zwężającą się skałę. Chmury zajmują dolną część panoramy.
2. W „⋮ → Działka i ogrodzenie” zmień koło na prostokąt lub przesuń jedną krawędź ręcznie i zatwierdź. Na czas prezentacji etapów i izolowania elementów obowiązują dotychczasowe zasady chowania otoczenia.
3. Po zmroku wybierz „⋮ → Oświetlenie domu i działki”. Zostaw włączone obwody, ustaw dom na 0%, a ogród na 200%. Sprawdź trawnik przy ogrodzeniu, ścieżkę, podjazd oraz korony drzew. Zamień wartości i obejrzyj elewację. Zmiana mocy nie włącza wyłączonego obwodu. Oba ustawienia są zapamiętywane osobno dla każdego domu. Oświetlenie wnętrz pozostaje niezależne.
4. Dotknij logo. Nazwa i znak zostają w swoim miejscu, obraca się strzałka. W jednym przewijanym menu są wygląd modelu, dodanie domu z linku, „Więcej” do analizatora, domy, źródło i koszty. Sprawdź szybkie otwarcie i cofnięcie, także z klawiaturą w poziomie.
5. „Etapy” rozsuwa oś od środka przycisku. Przeciąganie i odtwarzanie służą do podglądu. Dotknięcie nazwy otwiera listę i edycję, a po zamknięciu osi wraca zapisany stan. Zmiana podglądu nie zmienia wysokości zarezerwowanej dla sterowania kamerą.
6. W „Statystykach” porównaj cały dom, piętro i pokój w dzień i nocą. Wykresy na podłodze i obsługa wpisów pozostały. Zmienione są tafle, przełączniki, kolory napisów i menu.

## Koszt szkła

W wersji 1405 źródłem szkła był już wspólny RenderNode z bieżącą teksturą widoku 3D. Nie znaleziono cyklicznego PixelCopy ani przetwarzania zrzutów na CPU w tej ścieżce. Każda widoczna tafla nadal wymaga własnego obszaru rozmycia. Najważniejsze źródła pracy przy rozwijaniu menu to zmienne wymiary, odtwarzanie łańcucha efektów oraz równoległa kompozycja różnych wersji logo.

- Android 12 i nowsze korzystają domyślnie z TextureView i rozmycia GPU. Przełącznik i odczyt starej preferencji usunięto. Android 13 i nowsze dodają załamanie przy obrzeżu przez AGSL. Na starszych wersjach systemu pozostaje półprzezroczysta tafla.
- Przy gęstości od 2 pikseli na dp filtr pracuje w 1/3 rozmiaru liniowego, wcześniej w 1/2. Na ekranach o mniejszej gęstości pozostaje 1/2. Promień optyczny nadal wynosi 5 dp. Napisy i ikony są rysowane w pełnej rozdzielczości.
- Dla przykładowego panelu 1020 × 396 px przy gęstości 3, z marginesem filtra, bufor maleje ze 135 664 do 59 940 pikseli. Oznacza to 55,8% mniej pikseli pośrednich. Liczba ta nie określa zmiany FPS.
- Kod wykorzystuje poprzedni filtr i listę poleceń przy niezmienionych wymiarach i współrzędnych. Zwalnia zasoby przy zdjęciu tafli. W środku i poza widoczną krawędzią shader pobiera kolor raz. Przy krawędzi zachowuje efekt optyczny. Tło menu od razu ma docelowe wymiary, animacja zmienia skalę, położenie i przezroczystość.

## Trzy niezależne przeglądy kodu

| Obszar | Co wykryto i poprawiono |
| --- | --- |
| Kolor i czytelność | Procenty z pastelowych kategorii traciły kontrast. Cyfry używają koloru tekstu, a barwy kategorii zostały na wycinkach i znacznikach. Wybór pomieszczeń, grupowanie, edytor etapów i wybór układu uwzględniają porę dnia. |
| Gesty | Po szybkim puszczeniu osi uchwyt mógł wracać do opóźnionej pozycji. Teraz podąża za palcem, a animowane przejazdy służą odtwarzaniu. Stop ma znak kwadratu. Na krótkim ekranie menu przesuwa się nad klawiaturę. |
| Renderowanie | Wymiana logo, błysk dotykowy i zmiana wysokości nagłówka mogły powodować migotanie. Zostaje jeden znak, a drugorzędne elementy zanikają bez przestawiania układu. Ograniczono też pracę shadera poza widocznym obrysem. |

## Działka i światło

- Bryła wyspy powstaje razem z otoczeniem. Górna krawędź korzysta z 64 punktów dopasowanych do okręgu lub boków działki. Profil jest niesymetryczny, a spękania zachowują swoje miejsca podczas zmiany granic. Do istniejącego trawnika dochodzi jeden obiekt z 1088 trójkątami i czterema materiałami. Skała nie trafia do przebiegu rzucania cieni ani do kanału lamp ogrodowych. Nie zmienia wymiarów domu używanych do kadrowania.
- Chmury powstają z proceduralnego szumu na dolnej półkuli tła w trybie Kinowym. To nieruchoma panorama dopasowana do koloru nieba. Nie zajmuje osobnego przebiegu rysowania w każdej klatce. Odbicia i oświetlenie otoczenia mają nadal osobną mapę.
- Na elewacji zmiana mocy steruje oprawami, podświetleniem skosów, balkonów, wejścia i kinkietu. Lampy ogrodowe mają zmienną moc oraz zasięg proporcjonalny do pierwiastka z mocy.
- Słupki ogrodzenia oświetlają trawę, ścieżkę i podjazd za pomocą wspólnej mapy odległości od najbliższej oprawy. Mapa ma 256 × 256 jednobajtowych wartości, czyli 64 KiB. Zmiana suwaka modyfikuje parametry materiału. Promień zaniku przy 100% to 1,24 m, a przy 200% około 1,75 m. Jest to wizualne przybliżenie bez oddzielnej mapy cieni każdego słupka.

## Weryfikacja

- Lokalna próba obejmowała 135 zapisanych modeli scen, w tym różne wersje tych samych projektów. Sprawdzono 1350 konfiguracji działek i 54 112 położeń słupków, także przy ogrodzeniu na granicy ściany. Nie znaleziono punktów poza obrysem, brakujących narożników, zdegenerowanych trójkątów ani pominiętych słupków. Największa różnica obrysów w tym teście geometrycznym była mniejsza niż 0,01 mm. Nie jest to miara dokładności odtworzenia rzeczywistego domu.
- W pomocniczej próbie JVM na maszynie kompilującej mediana z 17 powtórzeń po rozgrzaniu wyniosła 0,55 ms dla stworzenia siatki skały i 7,60 ms dla obliczenia panoramy 128 × 128 px na stronę z chmurami wobec 4,99 ms bez chmur. To jednorazowe obliczenia przy przygotowaniu zasobów. Wyniki nie obejmują przesłania do GPU.
- Przy pierwszym pomiarze test izolacji gór wykrył zmianę dolnej półkuli. Rozdzielono wywołania generujące góry i chmury. Zachowano dotychczasowy test gór.
- Podglądy bryły wykonano lokalnym rasteryzatorem testowym z geometrii Marcówek. Pokazują proporcje i kształty. Pomijają część materiałów, oświetlenie Filament i interfejs. Nie wykonano pomiaru FPS, sprawdzenia migotania ani testu instalacji na urządzeniu z Androidem.
- Gradle zakończył budowanie wersji 1406, kompilację testów urządzeniowych oraz Android Lint. Przeszły 783 z 786 testów JVM, pominięto trzy pomocnicze testy generujące dowody. Brak błędów Lint. Spośród 17 ostrzeżeń cztery dotyczą niewykorzystywanych napisów poprzedniego widoku etapów. Testy urządzeniowe zostały tylko skompilowane.
- Sprawdzono podpis przez apksigner, zgodność certyfikatu z 1405, identyfikator aplikacji, wersję, architekturę, klasy DEX, integralność archiwum i osadzone biblioteki. Wśród 38 plików zasobów i bibliotek zmieniły się dwa skompilowane materiały Filament. Lokalny analizator oraz model Marcówek pozostały w paczce.
- Pobrano całe APK z serwera w środowisku roboczym i porównano jego sumę SHA-256 z plikiem do instalacji. Odpowiedź HTTP 200, pobieranie fragmentów HTTP 206. Nie sprawdzono uwierzytelnienia w zewnętrznej przeglądarce użytkownika.

## Plik do instalacji

`BuildApp-1406-arm64.apk` ma 54 272 000 bajtów. Pakiet `com.buildplan.preview`, wersja `0.1406.0-owner`, ARM64.

SHA-256 `3545eecf7180dba20d9e0a1fddd0394d87430f0c4bf235b868a4fcfa47f088ab`
