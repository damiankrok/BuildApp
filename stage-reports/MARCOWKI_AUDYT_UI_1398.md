# Marcówki · audyt interfejsu i dwa kierunki wyglądu

**Rekomendacja do zatwierdzenia — układ A, oświetlenie B jako opcja „Kinowy”.** Dom pozostaje ekranem startowym. Koszty otwierają się w kontekście tego, co oglądam. Lokalizację wybieram na domu, szczegóły czytam pod nim. Zmiana wyglądu danych nie powinna ruszać kamery.

Audyt dotyczy kodu `d356dc67` (APK 1398), pięciu zrzutów właściciela oraz wcześniejszych lokalnych podglądów formularza, wydatków, wyboru miejsca i etapów. Dodatkowe podglądy są materiałem porównawczym ze starszego przebiegu. Najnowszy stan potwierdzałem w Compose. Makiety poniżej przedstawiają propozycję do oceny. Kod Androida, sterowanie i animacje w APK 1398 pozostają bez zmian.

## A · Dom w świetle dnia

![Marcówki, menu domu i podgląd ścian](artifacts/marcowki-ux-a/dom.jpg)

- **Nazwa i sam znak domu** stanowią jeden cel dotykowy. Domek ma ok. 44 dp, bez granatowej płytki. Dla jasnego tła przewiduję subtelny cień pod samą sylwetką. Żadnej zmiany ikony launchera. Prawa strona należy do warstw i dopasowania kadru.
- **Menu domu** otwiera od dołu pojedynczy panel. Trzy miniatury tego samego budynku pokazują różnicę stylów. W aplikacji proponuję Model, Kinowy i Realistyczny lub ostatnio używane. W makiecie umieściłem Makietę jako łatwo rozpoznawalny przykład. „Wszystkie style” zachowuje pozostałe. „Opcje” mieści szkło, jakość HDR, siatkę, autoobrót i inne ustawienia sceny. „Moje domy” pozostaje na górze panelu, analizator ma samodzielny wiersz.
- **Etap jest podglądem stanu.** Zamiast drugiej pary rozwijanych kafli proponuję krótką miarkę 17 etapów. Dotknięcie otwiera przegląd. W przyszłości można przesuwać palcem tylko po miarce. Obracanie modelu pozostaje na scenie. Podgląd nie zapisuje postępu. Realną zmianę wykonuje osobne „Ustaw etap”, powrót ma widoczny opis. 43% to wartość ilustracyjna, a pełna bryła pokazuje projekt.
- **Koszty i „Dodaj koszt”** pod kciukiem. Dotknięcie sumy prowadzi do statystyk, bezpośrednio dostępne są „Wpisy”. Plus z etykietą prowadzi do formularza jednym dotknięciem. Dopóki skanowanie paragonów nie działa, nie wymaga osobnego menu. Wyświetlanie przykładu na starcie służy wyłącznie ocenie makiety. W aplikacji pusta księga pokazuje 0 zł i „Dodaj pierwszy koszt”. Dane testowe wymagają świadomego wyboru.

### Statystyki i sterowanie domem

![Suma domu, parter i pokój](artifacts/marcowki-ux-a/koszty.jpg)

**Jedna decyzja na każdym poziomie.** Na górze wybieram cały dom, parter lub poddasze. Wybór pokoju przez podłogę albo listę. Miętowy obrys i krótka nazwa pokazują bieżący pokój. Strzałka i systemowe Wstecz prowadzą tą samą drogą — wpisy → pokój → piętro → dom → poprzedni kadr. Zmiana pokoju nie dopisuje kolejnych pozycji w historii. Można wejść do pokoju po nazwie bez precyzyjnego trafienia w mały fragment rzutu.

W koszcie parteru **91 500 zł** dotyczy całej kondygnacji, **29 295 zł** siedmiu pomieszczeń. Suma wynosi **120 795 zł**. Na zrzucie widać pięć kwot dających razem 19 775 zł. Pozostałe 9 520 zł z puli pokoi nie jest widoczne na tych etykietach. Kod pomija etykiety, jeżeli kolidują lub wychodzą poza kadr. W makiecie małe pokoje dostają punkt, lista zawiera wszystkie siedem. Wspólnych wydatków nie rozdzielamy ponownie na pokoje.

| Co właściciel chce wiedzieć | Domyślny widok | Dalszy krok |
|---|---|---|
| Ile pochłonęła cała budowa? | Suma domu, wydatki wspólne i piętra, wspólny pasek proporcji | Piętro lub „Kategorie i etapy” |
| Ile wydałem w konkretnej części domu? | Rzut ze znacznikami i kwotą wspólną | Podłoga albo lista pomieszczeń |
| Na co poszły pieniądze w salonie? | Zaznaczony pokój, suma i pierścień przy legendzie | Wiersz lub segment otwiera wpisy, środek wszystkie trzy |
| Co składa się na kategorię? | Posortowane kwoty i poziome paski o wspólnej skali | Filtr i lista dokumentów |
| Ile kosztował stan surowy? | W „Etapach” rozdzielić koszty danego etapu i sumę narastająco do kamienia milowego | Pokazać składowe i uniknąć ponownego doliczania poprzednich etapów |

Proponuję zachować obecną możliwość pokazania wykresu w świecie 3D jako opcję „Wykres na modelu” w ustawieniach widoku. W tej makiecie sprawdzamy alternatywę z pierścieniem w panelu. Obecne przełączniki „Model / Koło / Lista” nie muszą zajmować miejsca na każdym ekranie. Przy wielu kategoriach i dużym tekście pierwszeństwo ma lista. Przy bardzo małych wycinkach pozostaje pełnowymiarowy wiersz. Przy podziale 51,3% + 32,8% + 16% różnica 0,1 punktu wynika z zaokrąglenia etykiet. Geometrię obliczamy z kwot.

![Porównanie kategorii, wejście do wpisów i karta kosztu](artifacts/marcowki-ux-a/wpisy.jpg)

**Dodawanie i edycja.** Na wierzchu kwota, opis, kategoria, miejsce, rodzaj i data. Lokalizację dziedziczymy z wybranego pokoju. Podział na kilka pomieszczeń, robocizna z materiałami, notatka, dokładny etap i inne szczegóły pozostają dostępne. W aplikacji zachować wskazywanie miejsc na planie jako alternatywę dla pola wyboru. Po zapisie wrócić do tej samej kategorii i pozycji listy. Gdy wiersz pokazuje udział kosztu, edytor ma osobno pokazać pełną wartość dokumentu i udział tego pokoju. Dane przykładowe są tylko do odczytu.

![Wybór pomieszczenia, poddasze i wejście do analizy](artifacts/marcowki-ux-a/pomieszczenia.jpg)

**Analizator.** Jeden główny cel „Dodaj dom z linku”. Podczas pracy pokazać bieżącą czynność i możliwość powrotu do domu. Widok wyniku powinien odróżniać elementy odczytane od przybliżonych. Konfigurację usługi i narzędzia diagnostyczne przenieść poziom głębiej. Bez automatycznego uruchamiania analizy po wejściu do ustawień.

## B · Dom po zmroku

![Koncepcja kinowa z miarką na scenie, menu i poziomym wykresem](artifacts/marcowki-ux-a/wieczor.png)

Wariant ilustracyjny. Model ma ciepłe światło, miarka leży na scenie, a dolny pasek daje bezpośredni dostęp do widoku, dodawania i kosztów. Pokój ma jeden rozkładany panel i poziomy pasek udziałów. Wysoka czytelność wieczorem, więcej przestrzeni na model i legendę. Minusy to mniej oczywisty sam plus i trudniejszy kontrast na dworze. Wygenerowana grafika pokazuje nastrój. Układ pomieszczeń, światła i symbol domu są ilustracyjne. Docelowo w obu wersjach pozostaje oryginalny znak z A i geometria aplikacji.

**Wybór.** Widoczna akcja „Dodaj koszt” i powiązanie wydatków z planem przemawiają za A. Nie wdrażałbym dwóch odrębnych sposobów sterowania dla dnia i wieczoru. Wariant B może zmieniać światło i kolory bez zmiany położenia działań. Prostszy pasek z B dobrze sprawdzi się we wspólnych kosztach, pierścień z A w pokoju.

## Audyt Impeccable 4.3.1 · Android

**Zgodność z platformą — spełniona częściowo.** Nawigacja Wstecz, obsługa klawiatury i użycie natywnych kontrolek są rozpoznawalne dla Androida. Główne problemy to kilka różnych znaczeń zamknięcia, konflikt gestów z kamerą i zależność ważnych informacji od grafiki 3D. Ocena ekspercka obejmuje widoczne ekrany i kod. Nie stanowi certyfikacji dostępności.

| Obszar | Ocena | Najważniejsza obserwacja |
|---|---:|---|
| Dostępność | 2/4 | Istnieją etykiety i listy alternatywne. Same znaczniki rysowane na planie nie są osobnymi elementami TalkBack. |
| Wydajność | 2/4 | Są buforowanie, leniwe listy i filtrowanie GPU. Koszt szczytowy przy zmianie kadru i rozmiaru panelu wymaga pomiaru. |
| Wygląd i motyw | 2/4 | Jedna paleta i skala typografii, ale widoczny przeskok od jasnego szkła do ciężkiej ciemnej karty. |
| Zgodność z Androidem | 3/4 | Systemowe Wstecz i bezpieczne marginesy działają w kodzie. Własne gesty i kilka mechanizmów zamknięcia wymagają dopracowania. |
| Adaptacja | 3/4 | Układ boczny w poziomie, próg dużego tekstu i alternatywna lista. Przy małej wysokości można stracić pasek pięter. |
| **Razem** | **12/20** | **Akceptowalny prototyp, wymaga znaczących zmian.** |

10 ustaleń. P0 — 0 potwierdzonych blokad, P1 — 4, P2 — 5, P3 — 1. Ścieżki poniżej względem [kodu aplikacji](../apps/android/app/src/main/java/com/buildplan/preview). Priorytet opisuje wpływ na użytkownika. Wydajność jest oceną ryzyka.

| Priorytet i obszar | Dowód i wpływ | Proponowana poprawka |
|---|---|---|
| P1 · dostępność | `ui/SpendingDrawing.kt:200–213,244–261`, `ui/HouseStatistics.kt:200–209`. Kwoty znikają przy kolizji, a komunikat o przykładzie zastępuje kwotę wspólną. Sam rysunek nie tłumaczy sumy. | Trwale pokazać podział wspólne/pokoje. Lista z kwotą, nazwą, piętrem i stanem wyboru jako równorzędna droga. `/impeccable clarify` |
| P1 · sterowanie | `ui/HouseStatistics.kt:245–255,334–343`, `ui/StatisticsControls.kt:43–72`. Dwa krzyżyki oznaczają wyjście ze statystyk i zakończenie przykładu. Lewa ikona zmienia funkcję z kadrowania na powrót. | Jedno Wstecz. Nazwany przełącznik danych testowych i stałe miejsce dopasowania kadru. `/impeccable distill` |
| P1 · czas wejścia | `ui/HouseLoader.kt:60–85,92`, `ui/HouseLoaderMotion.kt:96–122,158–166`. Po odczycie modelu logo może jeszcze przejmować dotyk przez kilka sekund. | Oddzielić gotowość do sterowania od końca ilustracji. Szczegóły niżej. `/impeccable animate` |
| P1 · formularz | `ui/CostEntryCard.kt:235,297–301,1701`. Pierwszy dotyk i semantyka pól są blokowane do 95% otwarcia. | Udostępnić pole po ustaleniu jego geometrii. Zabezpieczyć wyłącznie gest otwierający przed przeniknięciem. `/impeccable harden` |
| P2 · organizacja | `ui/HouseWorkspace.kt:1138–1255`, `ui/HouseSwitcher.kt:175–218,274`. Wygląd, diagnostyka i czynności są rozrzucone pomiędzy menu i przełącznik domów. | Logo jako wejście do ustawień domu, miniatury zamiast listy stylów, jeden wiersz analizatora. `/impeccable distill` |
| P2 · adaptacja | `ui/HouseStatistics.kt:230–280`, `ui/StatisticsControls.kt:108–138`. Na małej wysokości pasek pięter bywa ukryty. Długi tytuł rywalizuje z kwotą. | Dwie linie nagłówka, stała droga do listy, pełna nazwa w szczegółach i TalkBack. Przy szerokim ekranie panel boczny. `/impeccable adapt` |
| P2 · wygląd | `ui/Theme.kt:35–63,116,235–252`. Ciemne arkusze na jasnej scenie tworzą odrębną warstwę wizualną i konkurują z domem. | Jasny i ciemny zestaw ról. Szkło na kontrolkach nad sceną, stabilna powierzchnia pod tekstem. Kontrast 4,5:1 dla małego tekstu, 3:1 dla dużego. `/impeccable colorize` |
| P2 · wydajność | `ui/Viewport.kt:114–151`, `render/FilamentCanvas.kt:93–115`. Pominięcie renderu nie usuwa całej pracy przed decyzją o narysowaniu klatki. | Zmierzyć osobno bezruch, obrót i nakładkę. Budzić animowane elementy zgodnie ze stanem. Utrzymać dym, słońce, detale i obsługę wyboru. `/impeccable optimize` |
| P2 · wydajność | `ui/LiquidGlass.kt:65–91`. Zmiana rozmiaru może ponownie rejestrować obszar i budować łańcuch efektów. | Zmierzyć koszt podczas rozwijania. Sprawdzić stabilny obszar próbki z przycięciem, zachowując aktualne tło GPU. `/impeccable optimize` |
| P3 · znak | `ui/HouseSwitcher.kt:84–97,362–385`. Znak ma pole 28 dp, margines 10% z każdej strony, gradient kafla i obrys. | Pokazać samo `drawBrandMark`, pole dotyku co najmniej 48 dp. `/impeccable polish` |

**Co zachować.** Jeden model jako miejsce nawigacji, zachowanie kadru po zamknięciu statystyk, zapisane oddzielnie koszty i przykład, indeksowanie statystyk poza głównym wątkiem, listy `LazyColumn`, pamięć podręczną pomiarów napisów, sterowanie z systemowym ograniczeniem ruchu i oddzielny panel w układzie poziomym. Nie ma powodu wracać do zrzutów pod szkłem.

## Przegląd ruchu · Emil Kowalski, review-animations

| Przed | Po zatwierdzeniu projektu | Dlaczego |
|---|---|---|
| Widoczne logo kończy obrót, składa dach, zatrzymuje się i odsłania dom. `HouseLoaderMotion.kt:49–62,158–166` | Pełny motyw zachować przy dłuższej analizie lub odtwarzaniu budowy. Po gotowości umożliwić gest i zakończyć oznaczenie krótkim wygaszeniem. | Oczekiwanie na kolejny obrót jest niezależne od wydajności renderera. |
| `PreviewViewModel.kt:376–393` zmiana prezentacji wymusza ponowne kadrowanie przez 320 ms i reset ręcznego kadru. | Usunąć dodatkowy ruch kamery przy zmianie kategorii i sposobu czytania. Kadrować na żądanie albo przy zmianie miejsca. | Zachowanie orientacji. Automatyczne kadrowanie ma sens przy faktycznym powiększeniu obszaru potrzebnego na bryłę i wykres. |
| `PreviewViewModel.kt:412–452,1751` rozbiórka 850 ms, pokój 380 ms, pozostałe przejazdy 550 ms. | Pierwsze odkrycie piętra może pozostać sekwencją objaśniającą. Powtarzany wybór sąsiedniego pokoju sprawdzić w 200–250 ms, z bieżącej pozycji. | Zostawić retargetowanie oraz brak powtórki dachu na tym samym piętrze. Lot 3D ocenić osobno od animacji przycisku. |
| `HouseWorkspace.kt:557–564` dotknięcie pokoju przed gotowością podłogi jest ignorowane. | Przy szybkiej zmianie respektować ostatni świadomy wybór z listy. Nie interpretować ruchu kamery jako wyboru pokoju. | Przewidywalna reakcja podczas przejścia. |
| `StatisticsControls.kt:99–107` gest na nagłówku sprawdza jedynie dystans 36 dp na końcu. | Rozważyć krótki szybki ruch i wolne przeciągnięcie jako dwa poprawne gesty. Zostawić widoczne przełączanie. | Użytkownik może używać jednej ręki. Gest na scenie nadal steruje kamerą. |
| `CostChrome.kt:126–151,284` suma przelicza się przez 650 ms. | Natychmiast pokazać poprawną kwotę. W razie potrzeby krótko zaznaczyć zmianę barwą. | Przy pieniądzach należy szybko potwierdzić dokładną wartość. Formatowanie kolejnych liczb też kosztuje. |
| `Dock.kt:1017–1025` skala 0,96 przez 90 ms w obie strony. | Sprawdzić skalę 0,97 i 160 ms na nacisk, szybszy powrót 100 ms. Krzywa wyjścia `cubic-bezier(0.23,1,0.32,1)`. | Spokojna informacja zwrotna bez kolejnych zmian układu. |
| `Motion.kt:51–66,106–127` obecny ruch paneli jest asymetryczny, zachowuje punkt otwarcia i sprężynę bez przeskoku. | Zachować 220/150 ms dla małych paneli i punkt zaczepienia. Dla arkusza dolnego ruch od dolnej krawędzi, bez przelotu z logo przez całą scenę. | Źródło i kierunek ruchu mają tłumaczyć zmianę stanu. |

### Werdykt ruchu

**Wstrzymać wdrażanie kolejnych efektów.** Najpierw usunąć blokadę po załadowaniu domu i utratę pierwszego dotyku. Potem uprościć przejścia kamery i licznika. Przy ograniczonym ruchu zachować od razu docelowy kadr i czytelne zaznaczenie bez lotu oraz demontażu. W aplikacji istnieje już polityka ograniczenia ruchu. Nie trzeba dokładać drugiego systemu.

**Pomiar logiki logo.** Na skompilowanej klasie Androida z APK 1398 wywołano `HouseLoaderMotion.doneAtMs(t) − t` dla każdego całkowitego `t` od 1 do 30 000 ms. Gdy animacja jest już widoczna, do zakończenia pozostaje **2391,2–3996,2 ms**. Dla gotowości w 700 ms od początku znaku pozostaje 2564 ms, dla 701 ms już 3794,6 ms. Przyczyna to oczekiwanie na koniec pełnego obrotu. Szybkie odczyty przed pokazaniem znaku, błędy i wyłączony ruch mają inne ścieżki. To wynik obliczeń sekwencji, nie pomiar FPS ani czasu od uruchomienia aplikacji.

### Sprawdzenie przed implementacją i po niej

- Sprawdzone w makiecie A — 12 ekranów przy 320×640, 360×740, 393×852 i 412×915 pikselach CSS, przejścia do pokoi i z powrotem, 98 sprawdzeń sum dla grup, próbny zapis z groszami, odrzucenie ujemnej wartości i edycja. Statyczne stany przełączają się bez animacji. Makieta umożliwia edycję jednego próbnego kosztu w pamięci, nie zapisuje w aplikacji ani nie uruchamia analizatora. Miniatury to wizualizacje geometrii Marcówek ze sceny aplikacji w osobnym rendererze. Nazwy części pomieszczeń, uproszczone style i stan budowy są poglądowe.
- Do sprawdzenia na Androidzie — dostępność TalkBack, powiększenia czcionek 1,3× i 2×, klawiatura z otwartym formularzem, obrót ekranu, powrót gestem, przerwanie przejścia po zmianie piętra. Jedyny wskazany emulator `emulator-5570` był niedostępny.
- Na S25 Ultra oraz słabszym urządzeniu powtórzyć te same gesty dla starej i nowej wersji. Osobno zmierzyć rozruch, moment gotowości i pierwszy przyjęty dotyk, obrót przy otwartej nakładce, wybór trzech pokoi, przewijanie długiej listy i zapis kosztu. Zarejestrować Perfetto FrameTimeline, p95/p99 czasu CPU i GPU, klatki po terminie i zużycie pamięci. Przy 60 Hz na klatkę jest 16,7 ms, przy 120 Hz 8,3 ms. Oddzielić bezruch i animację tła od ruchu sterowanego palcem.
- Po decyzji kolejność proponowanych prac to `/impeccable distill`, `/impeccable clarify`, `/impeccable adapt`, `/impeccable harden`, `/impeccable optimize`, `/impeccable animate`, ponowny `/impeccable audit` i na koniec `/impeccable polish`. Etapy można zlecić pojedynczo, razem lub w innej kolejności.

### Źródła i ograniczenia

[Produkt](../apps/android/PRODUCT.md) · [Wytyczne projektu](../apps/android/DESIGN.md) · [Oryginalny znak](../apps/android/design/brand/README.md) · [Warstwy](../apps/android/app/src/main/java/com/buildplan/preview/ui/brand/BrandMark.kt) · [Sekwencja ładowania](../apps/android/app/src/main/java/com/buildplan/preview/ui/HouseLoaderMotion.kt) · [Poprzednie warianty](STATYSTYKI_V9.md) · [Impeccable dla aplikacji natywnych](../.claude/skills/impeccable/reference/audit.native.md) · [Review Animations](https://github.com/emilkowalski/skills/blob/main/skills/review-animations/SKILL.md) · [Standardy ruchu](https://github.com/emilkowalski/skills/blob/main/skills/review-animations/STANDARDS.md).

Wcześniejszy opis powierzchni oraz automatyczny plik `design.json` są częściowo starsze od wytycznych i aktualnego interfejsu. Pierwszeństwo miały bieżące zrzuty, kod i decyzje właściciela. Po wyborze kierunku można odświeżyć opis wizualny i utrwalić decyzję, czy kolejne iteracje zaczynać od planszy, czy od prototypu w kodzie.
