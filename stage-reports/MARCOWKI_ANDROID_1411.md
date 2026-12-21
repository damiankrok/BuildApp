# BuildApp 1411 · Uruchamianie trybu kinowego, chmury, ogrodzenie i dotyk

Renderer i ogrodzenie z wersji 1410 (`1b56e8ff`), dotyk i wydanie 1411 (`0c95f843`). Wersja podglądowa na Androida, ARM64.

## Dlaczego aplikacja się zamykała

W próbie z zapisanym trybem **Kinowy** i domem Marcówki Android 13 przerwał uruchamianie wersji 1409. W logu procesu `com.buildplan.preview` wywołanie prowadziło z `FilamentModelRenderer.setScenery` przez `Atmosphere.kt:68` do `Texture.generateMipmaps`. Filament zgłosił `Texture usage does not have GEN_MIPMAPPABLE set`. Przy kolejnym starcie aplikacja wczytywała poprzedni wybór i ponownie dochodziła do tego samego miejsca.

Próbę porównawczą wykonano na emulatorze x86_64. Starszy pakiet używał kodu DEX i zasobów z wydania ARM64 1409 oraz bibliotek emulatora z wcześniejszej kompilacji. Odpowiadające im biblioteki ARM64 obu wydań miały identyczne sumy kontrolne. Niezależnie od emulatora operacja na teksturze RGBA8 o wymiarach 512 × 512 i dziesięciu poziomach odtworzyła awarię w natywnym Filament. Po zmianie uprawnień tekstury na `DEFAULT or GEN_MIPMAPPABLE` udało się wygenerować poziomy i powiązać teksturę z obydwoma materiałami. Poprzedni test wiązania materiałów pomijał generowanie poziomów. Nowy test urządzeniowy `CinematicStartupTest` dwukrotnie tworzy i zwalnia atmosferę z rzeczywistymi zasobami APK.

## Wnioski trzech niezależnych przeglądów

| Obszar | Wniosek i poprawka |
| --- | --- |
| Chmury | Małe półprzezroczyste kłębki rozmywały się na tle jasnej podstawy. Zaokrągliłem grzbiety, zagęściłem ich nakładanie i zostawiłem nieprzezroczystą warstwę pod nimi. Udział pikseli z kryciem ponad 50% w samej masce pojedynczego obłoku wzrósł z około 26% do 44%. Te liczby dotyczą tekstury pojedynczego obłoku. |
| Skala i głębia | Przy wyspie widać 42 przestrzenne formacje z zielenią. W dali dwa pierścienie obejmują łącznie 72 grupy sylwetek i dodatkowe pasmo 30 kłębów. Płaszczyzny skał zajmują stałe miejsca w świecie 3D. Przy patrzeniu pionowo w dół odległe sylwetki stopniowo znikają, żeby uniknąć widoku płaskich kart. |
| Kolor i światło | Połączenie jasnych chmur i mgły zacierało kontury. Wprowadziłem kremowe światło na grzbietach, chłodniejsze cienie i słabsze rozjaśnianie skał. Zostały dotychczasowe mapowanie tonów i ekspozycja domu. Kolor powstaje proceduralnie i zmienia się z porą dnia. |
| Koszt renderowania | Trwała geometria i wspólna tekstura obsługują dwie grupy rysowania atmosfery. Ruch nadają shadery. Dalszy plan to uproszczenie geometryczne bez pełnej symulacji objętościowej chmur. |

## Jak powstaje ogrodzenie

Po budowie domu fala przechodzi po obwodzie działki. Słupek wraz z lampką wyrasta od podstawy, po 108 ms od jego startu rozwija się przęsło. Przerwy na przejścia pozostają wolne. Brama pojawia się na końcu. W trakcie budowy układa się podjazd, a światło na ziemi narasta po ustawieniu słupków. Po zatwierdzeniu nowego obrysu animacja rusza dla nowej działki. Włączenie ograniczonego ruchu pokazuje wynik od razu.

Wierzchołki jednego elementu mają ten sam punkt oparcia i czas startu. Renderer przekazuje wspólny czas do istniejących grup geometrii. Liczba wywołań rysowania ogrodzenia nie rośnie o jedno na każde przęsło. Harmonogram zajmuje do 2,893 s przy płynnym odświeżaniu. Po długiej klatce postęp jest ograniczony do 64 ms, więc na wolnym urządzeniu całość może trwać dłużej.

## Sprawdzenie wersji 1410

- Sprawdzenie danych animacji, obrzeża wyspy, źródeł wodospadów i położenia lampek objęło 135 scen, 2430 wariantów działek i 102 963 słupki. Wszystkie przeszły. Wierzchołki sekcji mają spójne czasy i skończone współrzędne.
- Osobny test OpenGL ES 3.2 na Mesa skompilował i połączył 28 kombinacji shaderów trzech materiałów. Porównanie roboczych widoków z kilku kątów posłużyło do oceny sylwetek, styku skał z chmurami i ciągłości ruchu.
- W teście prostokątnej działki Marcówek 57 słupków otacza dom. Kod ruchu wierzchołków wyodrębniony z materiału w APK sprawdziłem na tej geometrii w dziesięciu chwilach. Liczba zajętych pikseli rosła od 0 do 10 243, a ostatnia klatka pokryła tyle samo pikseli co ogrodzenie bez animacji. Brama ruszyła po 2523 ms. To kontrola geometrii w uproszczonej projekcji, bez pomiaru FPS telefonu.
- Gradle zakończył budowę APK i kompilację testów urządzeniowych. Z 806 testów JVM przeszły 803, trzy testy pomocnicze generujące materiały porównawcze pominięto. Lint zgłosił 0 błędów i 14 ostrzeżeń. Test klasy `CinematicStartupTest` został skompilowany. Próbę startu na urządzeniu wykonano oddzielnie przez uruchomienie całej aplikacji.
- APK na ARM64 i pakiet do testu na x86_64 mają identyczne 12 plików DEX i 37 zasobów. Różnią się bibliotekami natywnymi. Wersja ARM64 ma ten sam identyfikator aplikacji i certyfikat podpisu co 1409.
- Wersja 1410 z zapisanym trybem kinowym na Androidzie 13 wyświetliła Marcówki, chmury i ogrodzenie. Przez 100 odczytów PID w ciągu 15 minut nie nastąpił restart procesu. Na części zrzutów emulatora widać okno o braku odpowiedzi systemowego interfejsu Androida. Nie można z tej próby wyprowadzić oceny płynności aplikacji ani czasu uruchamiania na rzeczywistym telefonie.

## Soczewka w wersji 1411

- Promień zwiększyłem z 78 do 156 dp. Pod palcem powiększenie obrazu wynosi w przybliżeniu 1,27× i płynnie spada do 1×. Przy krawędzi efektu przesunięcie i jego pochodna zanikają. Zniknęło skalowanie całego przycisku.
- Okrągłe menu obok logo dostawało na efekt dokładnie tyle miejsca, ile miało przed dotknięciem. Nowa warstwa ma przezroczysty margines o szerokości 12% promienia. Układ i pola dotykowe zachowują swoje wymiary. Dolny panel przestaje obcinać krawędzie po pełnym wysunięciu.
- Jedna soczewka obejmuje cały panel. W jej obrębie wyłączyłem standardową falę Material i usunąłem kurczenie się pól wyboru. To samo zachowanie mają panele statystyk i pomieszczeń, wybór domu i stylu, ustawienia, formularz, klawiatura kwoty oraz lista kosztów. Dodatkowe okna mają własną warstwę. Dotyk jest obserwowany bez przejmowania gestu.
- Android 13 i nowsze systemy stosują lokalne odkształcenie AGSL. Starsze systemy, ograniczenie ruchu oraz awaryjna ścieżka bez shadera dają delikatne miejscowe rozjaśnienie. Filtr korzysta z rysowanej warstwy panelu. Nie wykonuje zrzutów ekranu.
- W niezależnej próbie Skia skompilowałem kod shadera z aplikacji i sprawdziłem 75 kombinacji rozmiaru panelu, gęstości i punktu przyłożenia. W każdym teście zawartość po powiększeniu mieściła się w marginesie. Dla kapsuły 97 × 48 pikseli po naciśnięciu prawej części zabrakłoby 9 pikseli z lewej i 6 z pozostałych stron na dawnej warstwie. Próba testuje shader. Na wynik w aplikacji wpływają także kontenery Compose i fizyczne granice ekranu.

## Sprawdzenie wydania 1411

- Kotlin i testy urządzeniowe kompilują się. Z 807 testów JVM przeszły 804, trzy pomocnicze pominięto. Lint zgłosił 0 błędów i 14 ostrzeżeń.
- Zasoby i biblioteki ARM64 pozostały identyczne z wersją 1410. Porównałem bajt po bajcie 12 plików DEX i 37 zasobów wariantów ARM64 oraz x86_64 przedstawionych do próby wersji 1411. Wszystkie były zgodne.
- Podpis APK przeszedł weryfikację. Od wersji 1409 pozostał ten sam certyfikat. Prywatny serwer zwrócił cały plik oraz odpowiedź częściową na żądanie zakresu. Pobrany plik ma 55 097 664 bajty i sumę SHA-256 `2759430fd778e969e86aaab5a61e263794169b7591dc01385bf442707f4c4c92`.

## Przebieg prób na Androidzie 13

Do testu posłużył emulator x86_64 z 2 GB RAM, bez akceleracji KVM, z programowym renderowaniem grafiki. To środowisko pozwala odtworzyć awarię Filament i sprawdzić reakcje interfejsu. Sam interfejs systemu Android w trakcie rozruchu także zgłaszał brak odpowiedzi. Wyników czasowych nie można przeliczyć na klatki na sekundę na Galaxy S25 Ultra.

| Próba | Wynik |
| --- | --- |
| Start z zapisanym trybem kinowym, włączony „Żywy dom” | Pojawił się dom, oświetlenie, ogrodzenie i kłęby chmur. Błąd generowania mipmap z 1409 nie powrócił. |
| Przytrzymanie trzech kropek w trybie kinowym, ekran 432 × 960 | Po powiększeniu pozostał widoczny cały łuk z prawej strony. Po zwolnieniu dotyku otworzyło się menu. |
| „Dodaj koszt” w trybie kinowym | Przy ponownej próbie Android przekroczył limit obsługi dotyku i zakończył proces. |
| Wznowienie z tła podczas ładowania w widoku liniowym | Android zakończył proces po upływie limitu na obsługę zmiany aktywnego okna. |
| Osobny start, widok liniowy, ekran 320 × 640, wyłączony „Żywy dom” | Otworzył się formularz bez klawiatury systemowej. Podczas długiego nacisku na 6 widać było powiększenie również na 3, 5 i 9. Po puszczeniu kwota wynosiła 6 zł. Odrzuciłem zmianę. |
| Statystyki w tym samym uruchomieniu | Dotyk kwoty otworzył statystyki. Stan nadal wynosił 0 zł. Przytrzymanie „Kategorie” odkształciło panel, po puszczeniu pojawił się wybór kategorii, etapów, miejsc lub rodzajów. |

### Dwa przypadki braku odpowiedzi w 1411

Android odnotował dwa zakończenia procesu z powodu ANR. W pierwszym przypadku upłynęło 5004 ms oczekiwania na dotyk. System zarejestrował ostatecznie 6796 ms obsługi zdarzenia DOWN. Jeszcze przed tym dotykiem niektóre klatki zajmowały ponad 6 sekund. W próbce stosu główny wątek wykonywał ponowne składanie interfejsu Compose. W drugim przypadku upłynęło 5006 ms oczekiwania na odzyskanie aktywności okna. W próbce stosu widać przypisywanie materiałów przez `ModelEntities.build` → `applyAppearance` → `surfaceFor` w czasie wywołania `Viewport.kt:100`. W obu próbkach wątek był w stanie Runnable. Pojedyncza próbka informuje o miejscu wykonania w danej chwili, nie przesądza o przyczynie całego opóźnienia.

W kodzie 1411 początkowe przypisanie materiałów w `FilamentModelRenderer.kt:1975` poprzedza ponowne przypisanie dla faktycznego widoku w `setState`. To kandydat do ograniczenia pracy przy starcie. Przed usunięciem pierwszego przebiegu warto zmierzyć oba na urządzeniu i sprawdzić inicjalizację materiałów przezroczystych oraz przełączanie trybów. Obu przypadków ANR nie można uznać za rozwiązane w tym wydaniu.

### Co sprawdzić na telefonie

1. Zainstalować aktualizację bez usuwania danych. Kilka razy uruchomić Marcówki z zapisanym trybem kinowym. W trakcie jednego startu wyjść do ekranu głównego i wrócić.
2. Przy aktywnej scenie kilkakrotnie otworzyć i anulować „Dodaj koszt”. Porównać reakcję przy drzwiach domu i po oddaleniu kamery do widoku wyspy.
3. Przytrzymać i przesuwać palec przy prawym brzegu menu, na wyborze stylu, w statystykach i na klawiaturze. Sprawdzić również przewijanie, zmianę modelu i liczbę wprowadzonych cyfr.
4. Po ukończeniu budowy i po zmianie działki sprawdzić kolejność słupków, przęseł i bramy. Obejrzeć pasma chmur po oddaleniu i zmianie pory dnia.
