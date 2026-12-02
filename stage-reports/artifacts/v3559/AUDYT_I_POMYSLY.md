# Audyt modelu i wyglądu + pomysły na „życie”, etapy i koszty (po v3.55.9, 2026-12-02)

Dokument dla OWNER-a. Nic tu nie jest jeszcze zrobione: to lista ustaleń i propozycji do wyboru.

Jak sprawdzałem:
- skrypt po scenie pokazowej szukał ścian dwóch elementów leżących dokładnie w jednej płaszczyźnie (ryzyko migotania) i uskoków 0,5–30 mm;
- przejrzałem dane pomieszczeń i elementów w scenie;
- obejrzałem 12 renderów kontrolnych (8 stałych, 4 losowe) i Twoje zrzuty z APK 1370;
- przeczytałem kod wyglądów, kamery, etapów i menu.

Na telefonie niczego nie widziałem. Punkty oznaczone „do sprawdzenia na telefonie” to hipotezy.

## A. Poprawność modelu — co poprawić

| # | Ustalenie | Waga | Co proponuję |
|---|---|---|---|
| A1 | **8 z 13 pomieszczeń nie ma nazwy**, w tym największe (47 m², zapewne salon z kuchnią) i garaż (24 m²). Nazwę mają tylko: Pokój ×2, Łazienka, Korytarz, Pralnia. W aplikacji widać „Room main-room-0-3”. | wysoka | Odczytać nazwy z rzutów (analizator lub API) i dać Ci możliwość poprawienia. Bez nazw nie da się policzyć kosztów pomieszczenia. |
| A2 | **Spód domu ma dwa kolory**: krawędź tarasu (beż) i krawędź płyty (jasnoszary) stykają się pod garażem. | średnia | Jeden kolor odsłoniętych boków całej podstawy. |
| A3 | **Brak balustrady wokół otworu schodowego na piętrze.** Schody mają poręcz, otwór w stropie nie. | średnia | Ten sam moduł balustrady na wolnych krawędziach otworu. |
| A4 | **Wnętrze jest gołe**: podłogi bez wykończenia, wszystkie ściany w jednym kolorze, brak listew i sufitu. | średnia | Wykończenie podłogi według nazwy pomieszczenia (deska, płytka), listwy, kolor sufitu. Wymaga A1. |
| A5 | **Dwa obszary drewna nakładają się** na tylnym lewym panelu (1,4 m², ta sama płaszczyzna, ten sam kolor). Nie widać tego, ale to podwójna geometria. | niska | Scalić: obszar odrysowany zastępuje fragment odczytanego. |
| A6 | **Mały styk drewna i grafitu w jednej płaszczyźnie** przy końcu tylnego balkonu (ok. 150 cm²) oraz górne krawędzie dwóch okładzin na linii stropu (0,36 m², raczej zasłonięte). | niska | Do sprawdzenia na telefonie, czy tam migocze; jeśli tak, przyciąć jedną z okładzin. |
| A7 | **Okładziny to cienka „skóra” 3–5 mm przed ścianą**, a ramy okien stoją 2–3 mm od niej. Z dużej odległości słabszy telefon może to pokazać jako drżenie przy oknach. | do sprawdzenia | Jeśli drży: większy odstęp w głębi obrazu, bez zmiany geometrii. |
| A8 | **Kominy różnią się o 8 cm** (0,63×0,74 m i 0,55×0,66 m) i są gładkimi słupami bez obróbki przy dachu. | niska | Potwierdź, czy mają być równe. Dodać kołnierz przy połaci. |
| A9 | **Trójkątne przeszklenia**: szerokość zmierzona z elewacji (np. przód 3,26 m) nie zgadza się z wymiarem wydrukowanym (270). Konflikt jest zapisany, model trzyma pomiar z elewacji. | średnia | Twoja decyzja, która wartość jest prawdziwa. |
| A10 | **Dwa wykończenia bez dowodu** z przebiegu z API (oznaczone jako „potrzebny dowód”) oraz niedostarczone poprawki z tamtego przebiegu (usterka procesu). | średnia | Naprawić proces dostarczania poprawek, potem powtórzyć przebieg. |
| A11 | **Założenia zamiast danych**: wymiary desek, parapetów, balustrady schodów, czap kominów. Są oznaczone jako założenia. | informacja | Zostają, dopóki źródło nie poda wymiaru. |
| A12 | **Brak rynien, rur spustowych, schodków przy drzwiach i otoczenia.** | średnia | Lista gotowych elementów z v3.55.8. |
| A13 | **Okna dachowe po zdjęciu dachu** mogą zostawać w powietrzu. | do sprawdzenia | Jeśli zostają: mają znikać razem z dachem. |

Co jest w porządku: bryły są zamknięte, ścianki dochodzą do ścian, nie ma nakładających się płaszczyzn w różnych kolorach na widocznych elewacjach (poza A6), 129 modeli przechodzi reguły bez nowych błędów.

## B. Wygląd — co poprawić

| # | Ustalenie | Co proponuję |
|---|---|---|
| B1 | **Pierwszy ekran pokazuje najuboższy wygląd.** Domyślny „Model” nie ma dachówki, rysunku desek, konturu ani ziemi; tło jest prawie czarne i dom wisi w pustce. | Na start wygląd „domowy” (Realistyczny albo Baśniowy), a „Model” jako tryb roboczy. |
| B2 | **Brak otoczenia we wszystkich wyglądach**: ziemia to płaska płyta jednego koloru, niebo to jeden kolor. | Podstawka-makieta (krążek ziemi z zaokrągloną krawędzią), niebo z gradientem, trawa z fakturą. |
| B3 | **Szkło jest jednolite**: nie odbija nieba, nie ma połysku. | Odbicie nieba zależne od kąta patrzenia, jaśniejsza krawędź szyby. |
| B4 | **Światło stoi w miejscu**: jedno słońce na wygląd, bez pory dnia. | Patrz C4. |
| B5 | **Dym z komina jest tylko w trzech wyglądach**, drzwi i okna ruszają się tylko po dotknięciu. | Patrz C. |
| B6 | **Wyglądów jest 12 na jednej liście.** Trudno znaleźć właściwy. | Miniatury zamiast nazw; 3–4 wyglądy główne, reszta w „więcej”. |
| B7 | **Baśniowy, kolejność szkła i nowe deski nie były widziane na telefonie.** | Twoja ocena z APK 1371. |
| B8 | **Zmiana etapu przełącza bryłę skokowo** (według kodu elementy pojawiają się i znikają bez animacji). | Animacja wznoszenia, patrz C3. |

## C. „Życie” — co ma się dziać bez dotykania

Dziś po uruchomieniu nic się nie rusza. Obrót domu istnieje, ale jest domyślnie wyłączony i rusza dopiero po 5 s bezczynności.

Pierwsza paczka (największy efekt, mały koszt, korzysta z tego, co już jest):

1. **Przelot na powitanie.** Kamera startuje wysoko i daleko, opada łukiem do widoku domu w 2–3 s.
2. **Dom buduje się na starcie.** Fundament, ściany, strop, dach i okna składają się po kolei w 4–5 s. Etapy już wiedzą, który element należy do którego etapu.
3. **Łagodny ruch kamery domyślnie włączony.** Zamiast pełnego obrotu powolne kołysanie o kilkanaście stopni, które ustaje przy dotknięciu i wraca po chwili.
4. **Pora dnia.** Słońce wędruje, cienie się przesuwają, o zmierzchu zapalają się okna (wygląd Wieczór już to umie). Pętla trwa minutę albo idzie według zegara telefonu.
5. **Dom oddycha.** Dym we wszystkich wyglądach domowych; co jakiś czas uchyla się okno, brama garażowa podnosi się i opada.
6. **Reakcja na dotyk.** Dotknięty element lekko sprężynuje, telefon daje krótką wibrację, model ma bezwładność przy puszczeniu.

Druga paczka (otoczenie i postacie):

7. **Makieta na podstawce**: krążek ziemi, trawa, ścieżka do drzwi, kilka drzew kołyszących się na wietrze, żywopłot.
8. **Ludziki w stylu „duża głowa, małe ciało”**: mieszkaniec wychodzi na taras, pies biega po trawie, kot siedzi na parapecie.
9. **Ekipa budowlana powiązana z etapem**: murarz przy ścianach, dekarz na dachu, malarz przy elewacji. Widać od razu, na jakim etapie jest budowa.
10. **Auto wjeżdża do garażu**, gdy brama się otwiera.
11. **Chmury i ich cienie** przesuwające się po ziemi i dachu; ptaki.
12. **Pory roku i pogoda**: śnieg na dachu, deszcz, liście.

Trzecia paczka (efekty obrazu):

13. **Efekt miniatury**: rozmycie góry i dołu kadru, lekka winieta. Wzmacnia wrażenie makiety na stole.
14. **Rozsunięcie domu**: dach odjeżdża w górę, piętro unosi się nad parterem, zamiast znikać.
15. **Wieczorne światła**: lampy w drewnianych podsufitkach, ciepłe okna, światło padające na taras.

Zasada dla wszystkich: ruch jest prezentacją, nie zmienia modelu; wyłącza się przy oszczędzaniu baterii i przy wyłączonych animacjach systemu (tak już działa obrót).

## D. Etapy, koszty, wykresy i tabele — jak w to wejść

Stan dziś: etapy mają listę (17 pozycji), status, procent i oś czasu, która pokazuje dom na danym etapie. Każdy etap waży tyle samo. Kosztów nie ma: w menu jest tylko zablokowany wiersz „Koszty”.

### Pomysł główny: model jest interfejsem

Trzy poziomy, na każdy wchodzi się ruchem kamery, a nie zmianą ekranu:

1. **Dom.** Widok z zewnątrz. Wokół domu pierścień kosztów podzielony na etapy; pod domem oś czasu.
2. **Etap albo kondygnacja.** Dom ustawia się na wybranym etapie (reszta jest półprzezroczysta); obok słupek „plan / wydane”.
3. **Pomieszczenie albo element.** Twój pomysł: dach i piętro rozsuwają się, kamera wlatuje przez drzwi lub okno do pokoju i zatrzymuje się przed ścianą. Na ścianie jest tablica z listą wyposażenia i wykresem.

Uwaga do tablicy na ścianie: tekst narysowany w perspektywie 3D jest mały i trudny do czytania na telefonie. Proponuję, żeby tablica na ścianie była efektem wejścia, a po dolocie treść rozwijała się w zwykły, płaski panel przypięty do tej ściany. Zostaje wrażenie „jestem w pokoju”, a lista i wykres są czytelne i da się je przewijać.

### Wejścia

- menu domu → „Koszty” (widok całego domu);
- oś czasu → dotknięcie etapu → koszty etapu;
- dotknięcie pomieszczenia lub elementu → karta → „Koszty” → wlot kamery;
- z tabeli: każda pozycja ma „pokaż na modelu” (kamera leci do elementu i go podświetla).

### Co pokazać

- **Pierścień według etapów**: ile kosztuje każdy etap, który jest zapłacony.
- **Słupki plan / wydane** dla etapu, kondygnacji albo pomieszczenia.
- **Krzywa narastająca** wydatków w czasie z linią budżetu.
- **Tabela pozycji** z filtrem: etap, pomieszczenie, kategoria (materiał, robocizna, wyposażenie).
- **Koszt na modelu**: elementy zabarwione według kosztu albo według „zapłacone / do zapłaty”; cena unosząca się przy elemencie.
- **W pokoju**: pozycje wyposażenia; dotknięcie pozycji podświetla jej miejsce.

### Co jest potrzebne, zanim to powstanie

1. Nazwy wszystkich pomieszczeń (A1).
2. Przedmiar z modelu: powierzchnie ścian, podłóg, dachu, liczba okien i drzwi. Model to zawiera, trzeba to policzyć i pokazać.
3. Decyzja, skąd biorą się kwoty: wpisujesz ręcznie, z faktur, czy z cennika.
4. Przypisanie kosztu do etapu i do miejsca (pomieszczenie albo element).
5. Zapis danych na telefonie (dziś koszty nie są nigdzie zapisywane).
6. Wagi etapów (dziś równe).

### Proponowana kolejność

1. Nazwy pomieszczeń i przedmiar (dane).
2. Wlot kamery do pomieszczenia i rozsunięcie domu (ruch; przyda się też bez kosztów).
3. Karta pomieszczenia z płaskim panelem: na początek powierzchnie i lista elementów, bez kwot.
4. Ręczne wpisywanie kosztów, pierścień i tabela.
5. Koszty na osi czasu etapów, krzywa narastająca.

## Co bym zrobił najpierw

1. Pierwsza paczka „życia” (C1–C6) i wygląd domowy na start (B1): to odpowiada wprost na „model jest sztywny”.
2. Nazwy pomieszczeń (A1) i jeden kolor spodu (A2).
3. Wlot kamery do pomieszczenia jako podstawa pod koszty (D).
