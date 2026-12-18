# Android 1400 · Światło we wnętrzach Marcówek i położenie słońca oraz księżyca

Kod do wydania pochodzi z rewizji `f1a1e0e`. Zmiany dotyczą wyświetlania. Geometria modelu, kosztorys i lokalny analizator pozostają bez zmian.

## Sprawdzenie na telefonie

1. W Marcówkach dotknij logo i wybierz **Kinowy**. W menu **Pogoda i pora dnia** ustaw ręcznie **Zmierzch** lub **Noc**. Na początek wybierz bezchmurne niebo.
2. W widoku domu wybierz **Bez dachu**. Obejrzyj od góry poddasze i garaż. Strop nad salonem nadal zasłania parter. Sprawdź również dach przywrócony, bez otwartych przekrojów.
3. Otwórz **Statystyki**, w razie potrzeby wybierz dane przykładowe, a następnie parter. Obserwuj rozjaśnianie wnętrz w trakcie rozbiórki dachu. Przełącz piętro, wybierz podłogę, wróć do domu. W dzień te same wnętrza powinny być oświetlone światłem dziennym.
4. Wybierz **Telefon**. Sprawdź datę, godzinę, miasto i pozycje obu ciał niebieskich w panelu. Porównaj z widokiem ręcznym. Tryb automatyczny na noc bez widocznego księżyca pozostawia chłodne światło nieba i ciepłe wnętrza. Przy pełnym zachmurzeniu tarcza jest zasłonięta.

## Jak powstaje światło

- Aplikacja korzysta z siatek podłóg i wyznacza pozycje lamp wewnątrz pomieszczeń przy przygotowaniu sceny. Oświetlenie uwzględnia warstwy, widoczność ścian i przykrycie przez strop lub dach. Podczas rozbierania połaci jasność podąża za frontem przesuwających się dachówek.
- Ciepłe wypełnienie sięga do krawędzi podłogi. Na odsłoniętych piętrach dochodzi do 10 lokalnych świateł punktowych Filamentu. Dodatkowe światła trafiają do większych pomieszczeń po przydzieleniu pierwszej lampy na pokój. Dotychczasowe oświetlenie przy oknach zachowuje limit 6 źródeł. Po ponownym zamknięciu domu renderer usuwa zbędne lampy.
- To przybliżenie dla telefonu. Nie ma pełnej symulacji wielokrotnych odbić, gotowych map światła ani zależności od Unreal Engine. Lokalne źródła mają ograniczony zasięg i działają bez własnych map cieni. Światło może przenikać przez cienkie ściany. Przykrycie jest szacowane z granic brył, co może zawieść przy otworach w stropie lub nieregularnej połaci.
- Wspólny układ odniesienia przyjmuje południe od frontu (+Z renderera) oraz wschód po prawej stronie (+X). W Marcówkach odpowiada to garażowi na wschodzie. To ustawienie wizualizacji, bez geodezyjnego potwierdzenia położenia działki.
- Zegar korzysta z chwili UTC telefonu i wyświetla lokalną datę oraz godzinę. Miejscem obserwacji jest wybrana stacja, domyślnie Warszawa. Wybór „W pobliżu” pozostaje dobrowolny. Obliczenia astronomiczne odbywają się lokalnie, również offline, bez zapamiętywania współrzędnych telefonu.
- Model wykorzystuje skrócone szeregi astronomiczne, w tym przybliżoną paralaksę księżyca. Wysokość jest geometryczna, bez refrakcji atmosferycznej i przeszkód terenowych. Jasność księżyca uwzględnia oświetloną część tarczy. Tarcza w rendererze jest uproszczona, bez rysowania kształtu sierpa. Jasności są dobrane do ekspozycji miniatury.
- Co minutę w aktywnym widoku aktualizuje się kierunek i moc światła. Przy niezmienionej fazie dnia, widoczności źródła i pogodzie renderer pomija odtwarzanie materiałów i środowiska HDR. Sztuczne kołysanie słońca jest wyłączone w trybie zegara. Aktualizacje działają również w statystykach.

## Weryfikacja

- Gradle 8.14.3 i JDK 21. Spośród 742 testów JVM w 88 zestawach przeszło 739, a trzy przypadki generowania dodatkowych raportów zostały pominięte. Brak błędów. Android Lint zgłosił 0 błędów i 13 wcześniejszych ostrzeżeń. Testy urządzeniowe zostały skompilowane.
- Na modelu Marcówek sprawdzono przydział źródeł na odkrytych kondygnacjach w statystykach. Wszystkie 7 pomieszczeń na parterze i 6 na poddaszu otrzymało lokalne światło. Po zdjęciu samego dachu aktywnych jest 8 lamp w 7 pomieszczeniach, po zakryciu wszystkich pomieszczeń pozostaje 0 lamp wewnętrznych. Na drugim, większym modelu w 10 z 14 pomieszczeń działa osobna lampa, w pozostałych pozostaje ciepłe wypełnienie.
- Niezależne porównanie obliczeń skompilowanego kodu Kotlin z PyEphem 4.2, bez refrakcji. Sprawdzono 15 stacji, 17. dzień każdego miesiąca 2026 roku i 8 godzin co trzy godziny od północy UTC. Dla 1440 prób średnia i maksymalna odległość kątowa wyniosły dla słońca 0,0081° i 0,0157°, dla księżyca 0,0654° i 0,1661°. Maksymalna różnica oświetlonej części tarczy to 0,1263 punktu procentowego. Wyniki dotyczą pozycji na niebie dla tych samych współrzędnych. Nie wyznaczają błędu względem rzeczywistej działki ani dokładności obrazu na ekranie.
- Brak połączenia z dozwolonym emulatorem i z S25 Ultra. Do oceny na urządzeniu pozostają jasność ścian, prześwity, płynność animacji i obciążenie GPU.

## APK do oceny

Wydanie `com.buildplan.preview`, nazwa aplikacji **BuildPlan**, wersja `0.1400.0-owner`. Zbudowano cztery warianty i sprawdzono ich podpisy. ARM64 ma ten sam certyfikat co 1399. Wszystkie 37 plików modeli, analizatora, materiałów i bibliotek w katalogach `assets` i `lib` jest zgodnych z poprzednią wersją. W kodzie DEX sprawdzono obecność klas oświetlenia wnętrz i obliczeń nieba. Bezpośrednia ścieżka i przycisk strony prowadzą do tego samego pliku. Sprawdzono pobranie z serwera źródłowego i zgodność sumy kontrolnej.

- Plik `BuildApp-1400-arm64.apk`, 54 114 180 bajtów.
- SHA-256 `592f2550a22223b2c9cbed9d32e7643fde9836402e176d1eb31432dc82bb0b9c`.
