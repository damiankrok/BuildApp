# Statystyki kosztów i przekrój ścian

Audyt dotyczy aplikacji Android, od wejścia do domu przez otwarcie statystyk po odszukanie i poprawienie zapisanego wydatku. Punktem odniesienia była pierwsza iteracja statystyk `a8fb62b`. Kod po zmianach ma rewizję `e00a6a6`.

## Wydajność

| Miejsce | Co kosztowało czas | Co zmieniło się w aplikacji |
| --- | --- | --- |
| Wykres podczas ruchu kamery | Każde rysowanie obliczało kąty i położenia wierzchołków, tworzyło ścieżki wycinków i wywoływało pomiar podpisów. | Obrys pierścienia, zaczepy podpisów i pomiary tekstu są przygotowane po zmianie danych, wymiarów lub typografii. Klatka ponownie wykorzystuje ścieżkę i rzutuje punkty aktualną kamerą. |
| Lista wydatków i formularz | Kolejne odczyty sumowały całą księgę i sortowały wydatki. Wpisywanie nazwy mogło też od nowa sortować historię podpowiedzi. | Niezmienna wersja księgi zapamiętuje sumę, kolejność listy i historię nazw. Zapis, usunięcie i cofnięcie tworzą nową wersję. Agregacja wykresów działa poza wątkiem interfejsu. |
| Nieruchoma kamera | W oczekiwaniu na automatyczny obrót aplikacja mogła co klatkę ponownie sprawdzać narożniki wszystkich obiektów. Animacja budowy dwukrotnie pytała o ten sam stan klatki. | Wynik sprawdzenia kadru zależy od kamery, pozycji, rozmiaru okna i zajętego miejsca. Przy tych samych wartościach jest używany ponownie. Renderer i animacja budowy dzielą odczyt stanu klatki. |
| Dym nad kilkoma kominami | Gdy jeden komin znikał, a drugi nadal był widoczny, globalna flaga mogła pozostawić cząstki obu w scenie. Każda cząstka dostawała nowe tablice. | Renderer śledzi widoczność każdego komina. Wylicza cztery fazy dymu na krok animacji i współdzieli je między widocznymi kominami. Bufor transformacji jest używany ponownie. |
| Otwarcie domu | Wyznaczenie geometrii otoczenia i kształtu cienia kontaktowego wypadało podczas przygotowywania renderera na wątku interfejsu. | Te obliczenia są częścią przygotowania modelu w tle. Właściwe utworzenie zasobów Filament pozostaje na wątku renderera. |
| Powrót z tła | Utworzenie powierzchni mogło uruchomić pętlę jeszcze przed wznowieniem ekranu. | Początkowe wznowienie respektuje stan cyklu życia. Utrata aktywności usuwa wywołanie klatkowe. |

**Pomiar kosztu listy.** Na JVM porównałem oryginalną klasę księgi z rewizji bazowej z klasą po zmianie. Dane obejmowały 2 000 wydatków w przemieszanej kolejności. Jedna seria wykonywała 60 odczytów sumy i listy od najnowszego wydatku. Po rozgrzewce mediana dziewięciu serii wyniosła **18,627 ms czasu CPU wątku przed zmianą i 0,012 ms po zmianie**. Obie wersje zwróciły zgodną sumę kontrolną. Pomiar obejmuje powtarzane odczyty gotowej księgi. Pierwsze sortowanie po zmianie wydatku wciąż trzeba wykonać. Płynność animacji telefonu wymaga osobnego pomiaru czasu klatek.

**Szkło i praca w tle.** Aktywne szkło korzysta ze wspólnej tekstury domu i filtrów GPU. W audycie zachowano parametry rozmycia, refrakcji, cieni, okluzji i animacji. Filament pomija wysłanie klatki, kiedy obraz jest nieruchomy i wykorzystano klatki kończące zmianę. Przy aktywnym ekranie nadal sprawdza na sygnale odświeżenia, czy coś się zmieniło. Kod inicjalizacji analizatora odczytuje metadane i historię oraz sprawdza zapisane zadania. Wznowienie komunikacji wymaga zapisanego aktywnego zadania, a lokalny OCR ma osobną ścieżkę uruchomienia.

## Wygląd i obsługa

| Sytuacja | Problem z pierwszej iteracji | Obecne zachowanie |
| --- | --- | --- |
| Szukanie największego wydatku | Kolor oznaczał pozycję w rankingu. Ta sama kategoria mogła zmienić kolor przy wejściu na piętro. Czytelny wykaz kwot wymagał dodatkowego dotknięcia. | Kategoria zachowuje kolor przy zmianie zakresu. Na modelu widać pierścień z liniami prowadzącymi do procentów i nazw. Pod nim jest przewijana lista z pełnymi nazwami, udziałami i kwotami. |
| Przejście z domu do pokoju | Po przybliżeniu trudno było odczytać kontekst. Dotknięcie niewielkiej podłogi wymaga precyzji. | Nagłówek pokazuje kondygnację, pokój i sumę. Pokój można otworzyć dotknięciem podłogi lub wybrać z listy na piętrze. Wstecz prowadzi poziom wyżej, a krzyżyk pozwala opuścić statystyki. |
| Poprawa dodanej faktury | Wykres kończył się kwotą. Wydatek trzeba było odszukać osobno na liście domu. | Dotknięcie wiersza kategorii lub etapu otwiera pasujące wpisy. „Wpisy” pokazują cały bieżący zakres. Dotknięcie zapisanego wpisu otwiera dotychczasową kartę edycji z zapisem i usunięciem. Po zamknięciu karty pozostaje kontekst zestawienia. |
| Faktura dzielona między pokoje | Łatwo pomylić udział pokoju z wartością całej faktury. | Lista pokazuje przydzielony udział oraz pełną kwotę, gdy są różne. Jeden wydatek przypisany do dwóch pokoi na piętrze zajmuje jeden wiersz tego piętra. |
| Projekt i stan surowy | Sumy narastające obok kategorii sugerowały, że można je dodać do siebie. | Sekcja „Koszty narastająco” rozwija osobno projekt, stan surowy otwarty i zamknięty. Zamknięty uwzględnia otwarty oraz stolarkę. |
| Brak danych, wąski ekran i większa czcionka | Sam rysunek trudno odczytać bez koloru lub przy długiej nazwie. | Pusta księga umożliwia włączenie oznaczonych danych przykładowych. Pełne nazwy i kwoty są dostępne w liście obsługiwanej także przez semantykę Androida. Na rysunku procent jest na początku podpisu. |

Koszt domu obejmuje także wydatki przypisane całemu domowi i działce. Suma samych pokoi może więc być mniejsza od kosztu piętra, a suma pięter mniejsza od kosztu domu. Zmiana kategorii, etapu lub przypisania może usunąć edytowany wpis z aktualnego filtra. Pusty filtr ma własny komunikat i przycisk powrotu do wykresu.

### Dalsza edycja kosztów

Z domu do tej samej karty kosztu prowadzą dwie drogi. Licznik „Wydano” otwiera księgę domu, co pomaga znaleźć znaną fakturę. „Statystyki” pozwalają najpierw wskazać piętro albo pokój, a potem dotknąć kategorii i przejść do faktur składających się na jej kwotę. Na ekranie z otwartą kartą przycisk systemowy Wstecz zamyka kartę. W liście wpisów kolejne naciśnięcie prowadzi do wykresu.

| Sytuacja w następnej iteracji | Zachowanie obecnej wersji | Proponowana zmiana i kryterium sprawdzenia |
| --- | --- | --- |
| Przypadkowe zamknięcie formularza | Wstecz i dotknięcie tła zamykają formularz. Niezapisane poprawki przepadają, poprzedni zapis zostaje w księdze. | Po zmianie pola dać wybór „Kontynuuj edycję” lub „Odrzuć zmiany”. Formularz otwarty tylko do wglądu powinien zamknąć się od razu. |
| Edycja faktury oglądanej z pokoju | W zestawieniu widać udział pokoju i kwotę całej faktury. Formularz edytuje kwotę całej faktury i jej podział. | Gdy faktura ma wielu odbiorców, przy polu kwoty pokazać udział oglądanego pokoju po zmianie. Przykład do testu to zwiększenie faktury z 1 000 do 1 200 zł z zachowaniem udziału 40%. Pokój powinien pokazać zmianę z 400 na 480 zł. |
| Wydatek zmienił kategorię | Zapis przelicza zestawienie. Po przeniesieniu ostatniego wydatku do innej kategorii poprzednia lista może stać się pusta. | Komunikat po zapisie może nazwać nową kategorię i prowadzić do niej jednym dotknięciem. Po zamknięciu komunikatu użytkownik powinien zostać w pierwotnym zestawieniu. |

## Stylizowane końcówki w wersji 6

Po odsłonięciu kondygnacji rury mają poszerzony rant, a kable szerzej rozstawione żyły i wyraźne zakończenie osłony. Wysokość wystającej części geometrii jest skalowana 2,15 raza. Rozszerzenie w poziomie rośnie od punktu osadzenia do 5 razy, co zwiększa czytelność także w ujęciu pionowo z góry. Liczba i pozycje instalacji są takie jak w wersji 5.

Renderer włącza siatki dla kondygnacji wybranej w statystykach po zakończeniu zdejmowania dachu. Powrót do całego domu lub wyjście ze statystyk usuwa siatki z widocznej sceny.

![Porównanie parteru Marcówek w tym samym kadrze](artifacts/statystyki-przekroj/instalacje-v6.jpg)

## Rozstaw i rodzaje instalacji w wersji 5

W odsłoniętym przekroju widać metalowe rury o dwóch nominalnych średnicach (4,4 i 9 cm) oraz ciemne przewody. Grubość ściany ogranicza średnicę rury. Z nierówno zakończonej osłony przewodu wychodzą dwie lub trzy rozchylone żyły różnej długości z miedzianymi końcami. Część rur ma dodatkowe wygięcie przy wylocie.

Generator wybiera około jednej trzeciej odpowiednich ścian, najwyżej sześć miejsc na piętro. Zachowuje odstęp co najmniej 1,6 m między punktami osadzenia. Rozstaw i kształty powtarzają się po powrocie na piętro. Geometria jest grupowana według pięciu materiałów i zapamiętywana dla kondygnacji.

![Rozmieszczenie instalacji i detale na parterze Marcówek](artifacts/statystyki-przekroj/instalacje-v5.jpg)

## Pionowe końcówki w wersji 4

Z odsłoniętej ściany wystają krótkie końce instalacji o wysokości od 14 do około 29 cm. Grubsza rura jest pionowa i ma otwarty wylot z widoczną grubością ścianki. Cieńszy przewód lekko się odchyla. Oba rodzaje powstają z geometrii domu i dzielą jedno wywołanie rysowania na kondygnację.

![Marcówki, parter i zbliżenie wystającej rury](artifacts/statystyki-przekroj/koncowki-marcowki-v4.jpg)

## Instalacje w poprzedniej wersji 3

W trybie statystyk na górnych powierzchniach ścian pojawiają się krótkie miedziane przewody z dwiema obejmami. Ich pozycje i nachylenie pochodzą z trójkątów rzeczywistej ściany modelu. Każdy odcinek mieści się na jednej powierzchni i uwzględnia jej szerokość. Przewody są poglądową dekoracją przekroju. Koszty i dane budowlane pochodzą nadal z księgi i modelu źródłowego.

![Widok i zbliżenie poglądowej instalacji na parterze Marcówek](artifacts/statystyki-przekroj/instalacje-marcowki.jpg)

Ilustrację wygenerowano z trójkątów modelu i współrzędnych zwróconych przez kod aplikacji. Pokazuje kształt i skalę instalacji w uproszczonym oświetleniu. Na telefonie oświetlenie, cienie i materiały nakłada Filament.

| Model w APK | Liczba odcinków na kolejnych kondygnacjach, od najniższej |
| --- | --- |
| Bakopy | 22 |
| Jabłonkach | 11 |
| Lucernie | 10, 10 |
| Marcówki | 14, 10 |
| Rukoli | 14 |
| Werbenach | 17 |

Renderer tworzy jedną siatkę przewodów przy pierwszym wejściu na daną kondygnację i wykorzystuje ją ponownie po powrocie. Całe piętro korzysta z jednego materiału i jednego wywołania rysowania instalacji. Odcinek z dwiema obejmami ma 24 trójkąty. Powrót do widoku domu usuwa siatkę z aktywnej sceny.

## Weryfikacja i dalsze pomiary

Pakiet ARM64 ma identyfikator `com.buildplan.preview.visualglass`, wersję `0.3.0-owner` i podpis repozytorium dla wydań testowych. Aktualizuje poprzednią aplikację „BuildPlan 3D – test”. Wariant do oceny wyglądu zbudowano z `-PlocalAnalyzer=false`.

Zestaw JVM obejmował 690 testów. **687 przeszło, 3 pominięto, 0 błędów.** Nowe przypadki obejmują dzielenie jednej faktury między pokoje i późniejszą zmianę przypisania, powtarzalność przewodów na obu kondygnacjach oraz zachowanie pustej przerwy w ścianie. Zweryfikowano też podpis APK i odczyt wszystkich sześciu modeli dostarczonych w pakiecie.

**Próba na Androidzie 13.** W emulatorze x86_64 z programowym rendererem zainstalowałem ten sam wariant aplikacji i otworzyłem Lucernę. Drzewo dostępności potwierdziło model, nazwę projektu oraz przyciski „Dopasuj” i „Więcej”. Przy pierwszym uruchomieniu Android zgłosił brak odpowiedzi na zdarzenie fokusu po 5 s. Zarejestrowany stos wskazuje na początkowe składanie i pomiar interfejsu Compose. Emulator pracował bez sprzętowej wirtualizacji i bez fizycznego GPU. Pomiar czasu klatek podczas obrotu z otwartym „+” na S25 Ultra i na słabszym urządzeniu pozostaje do wykonania.

Ponowną próbę przeprowadziłem na wersji 3, z pięcioma fakturami w testowej księdze Lucerny. Android wyświetlał powtarzające się komunikaty o braku odpowiedzi procesów System UI i system. Próba dotykowa od wykresu do edytora pozostała niepotwierdzona. Testy rozliczeń obejmują zmianę przypisania i aktualizację kwot.

### Co zmierzyć na słabszym telefonie

- Pierwsze otwarcie domu obejmuje przesłanie geometrii do GPU. Na starcie pozostają synchroniczne odczyty rejestru analiz i stanu etapów. Warto rozdzielić ich czas od czasu pierwszej widocznej klatki.
- Obrót przy otwartym „+” obciąża kompozycję tekstury i filtrowanie szkła. Tę samą sekwencję gestów warto zmierzyć osobno od animacji zdejmowania dachu i od otwarcia karty wpisu. Miary to czas klatki p50/p95/p99, liczba spóźnionych klatek i maksymalna pamięć procesu.
- Najbardziej wymagające przypadki obsługi to długie własne nazwy, największa czcionka, poziomy ekran oraz faktura, która po edycji opuszcza wybraną kategorię. Przebieg z czytnikiem TalkBack i dotykiem wymaga próby na urządzeniu.
