# BuildApp 1408 · Marcówki nad chmurami

Kod aplikacji `afda4bf`. Pakiet podglądowy ARM64 do aktualizacji wersji 1407.

## Pierwsze uruchomienie

1. **Logo.** Podczas ładowania obserwuj żółty pasek i procenty. Odczyt sceny, krawędzie, pokrycie dachu, ogród, oświetlenie i przygotowanie nieba mają kolejne progi. Ostatnie 4% czekają na przekazanie modelu do renderera. To szacunek na podstawie etapów pracy. Nie mierzy liczby przeniesionych bajtów ani pozostałego czasu. Błąd wczytywania nie uruchamia pomyślnego zakończenia. Po odsłonięciu sceny zaczyna się osobna animacja budowy.
2. **Dodaj koszt.** Pierwszy widok ma własne przyciski 1–9, pod nimi przecinek, zero i ⌫. Wpisz przecinek i 07. Powinno wyjść 0,07 zł. Kolejne miejsce po groszach nie zmienia kwoty. ⌫ usuwa jeden znak. „Gotowe” lub Wstecz chowa siatkę. Stuknięcie kwoty otwiera ją ponownie. Przy poprawianiu wpisu pierwsza cyfra zastępuje dotychczasową sumę. Przy nazwie i notatkach pozostaje zwykła klawiatura. Kwoty dalej przechodzą przez ten sam parser pieniędzy.
3. **Widok kinowy.** Włącz „Żywy dom”, oddal kamerę i zniż ją prawie do poziomu płotu. Obróć wyspę. Widać wtedy różnicę między bliskimi i dalekimi planami. Wybierz też zmierzch i noc. Automatyczny ruch ma wspólny zegar z żywym domem, który może zostać wstrzymany przez menu, długą bezczynność, oszczędzanie energii lub ograniczenie ruchu.
4. **Działka.** Przytrzymaj obrzeże wyspy w widoku z terenem. Tolerancja wynosi 30 dp od rzutu dolnej lub górnej krawędzi ogrodzenia. Kamera przechodzi do wysokiego ujęcia. Przeciągnij jeden z czterech uchwytów lub stuknij liczbę przy nazwie strony i wpisz odstęp od ściany. Obramowanie podglądu jest rzutowane z przestrzeni 3D. Przesunięcie boku koła daje owal. Prostokąt można dosunąć do ściany na 0 m. Owal zatrzymuje się przed narożnikami budynku. Liczby u góry są wymiarami przybliżonymi zewnętrznego obrysu trawnika, z obrzeżem poza słupkami.
5. **Zapis.** Zanim wybierzesz „Zastosuj”, zmienia się wyłącznie uproszczona siatka i położenie słupków. Podgląd nie wycina bram i nie pokazuje końcowych mocowań do muru. „Anuluj” i Wstecz przywracają poprzednie ujęcie. Zatwierdzenie przelicza działkę, skałę, bramę, podjazd, kostkę oraz mapę światła w tle. Zapis dotyczy aktualnego domu. Edytora nie ma już pod ⋮.
6. **Panel i dach.** Uchwyt aplikacji jedzie nad kwotą i etapami. Systemowy wskaźnik Androida jest niezależny. Przy widocznym pokryciu stuknij kilka razy dach albo logo. Do pięciu grzbietów fali może być widocznych jednocześnie, kolejne czekają w kolejce. Krótki odstęp rozdziela bardzo szybkie stuknięcia. Wyłączenie „Żywego domu” zachowuje ręczną falę przy włączonych animacjach systemowych.

## Co zmieniło się względem zdjęć z 1407

| Obserwacja | Poprawka w 1408 |
| --- | --- |
| Płytki spód pod równą płytą trawy | Po trzech wariantach sylwetki wybrano zwężenie z nieregularnymi, wystającymi filarami. Dla koła Marcówek o średnicy ok. 34,4 m głębokość skały wzrosła z ok. 21 do 40 m. Geometria ma nadal 1088 trójkątów. Shader dodaje pionowe spękania i mech. |
| Kilka osobnych jasnych obłoków | Trzy plany z 21 przesuwającymi się obłokami. Obrzeża i wnętrza zmieniają się powoli, w tle pojawia się 13 skalnych szczytów i strugi wody. Dwie dodatkowe kaskady zaczynają się pod przeciwległymi krawędziami działki. |
| Płaski daleki plan | W trybie kinowym odległość kamery steruje mgłą wysokościową Filament, poświatą i winietą. Z bliska dodatkowa mgła zanika. Wygląd nieba pozostaje niezależny od mapy oświetlenia domu. |
| Znikał gruby pas nad garażem | Eksport przypisał front i drewniany spód do bryły płaskiego dachu. Teraz dwie powierzchnie współdzielą oryginalne bufory dachu, ale ich widoczność, ruch i wybór zależą od sąsiedniej ściany. Dopasowanie uwzględnia poziom, odległość, wspólną długość i materiał. Odrzucono pierwszą próbę przenoszenia geometrii, bo zmieniała gabaryty ścian i psuła pięć testów. |
| Filtr piętra ukrywał płot i podjazd | Przy oglądaniu domu „Bez dachu” i „Parter” pozostawiają ogrodzenie. W podglądzie etapów wprowadza je „Ogród”. Statystyki i izolowanie elementu nadal upraszczają otoczenie. |

Dalsze szczyty i chmury są płaszczyznami z proceduralnym materiałem. Mają położenie w przestrzeni, dają paralaksę i mieszczą się z Księżycem oraz wodą w jednym wywołaniu rysowania. To przybliżenie. Widok pionowo z góry spłaszcza dalsze formy. Brakuje symulacji wody, pełnych chmur wolumetrycznych i swobodnie zwisających roślin z referencji. Zostawiłem działkę użytkownika wolną od nowych jezior i strumieni.

## Przegląd wcześniejszych próśb

| Obszar | Co jest w kodzie | Co pozostaje do sprawdzenia lub uzupełnienia |
| --- | --- | --- |
| [Szkło i nawigacja](MARCOWKI_ANDROID_1406.md) | Na Androidzie 12+ wspólny RenderNode i rozmycie GPU pod panelami, bez cyklicznego PixelCopy. Wygląd domu i analiza pod logo. Widoki i pora dnia pod ⋮. | Starsze systemy mają uproszczone szkło. Koszt nakładania kilku tafli i migotanie przy otwieraniu menu wymagają próby na urządzeniu. |
| [Statystyki i koszty](MARCOWKI_ANDROID_1405.md) | Kwota otwiera statystyki, przytrzymanie listę. Dostępne są wykresy na podłodze, wybór pokoju, kondygnacji i całego domu, edycja wpisów, podział w groszach, kategorie, rodzaje, miejsca i etapy. Stan otwarty sumuje fundamenty, ściany, strop i dach. Zamknięty dodaje stolarkę. Projekt jest osobny. | Skanowanie paragonów nadal oczekuje na wdrożenie. Podsumowań stanu otwartego i zamkniętego nie należy sumować. Widoki pomieszczeń zależą od dostępnego planu. |
| [Dom i animacje](MARCOWKI_ANDROID_1407.md) | Trzy widoki, odsłanianie pięter, budowa na gotowym terenie do zapisanego etapu, dotyk dachu, bram, drzwi i okien. W przekroju statystyk procedura umieszcza wystające przewody i rury na ścianach. | Bez testu na telefonie pozostaje ocena trafiania w małe obiekty i płynności przejść. Statyczny znak w rogu uruchamia falę na domu. Sam znak w rogu nie składa się od nowa przy dotyku. |
| [Oświetlenie](MARCOWKI_ANDROID_1402.md) | Mapy powierzchni, ciepłe wnętrza, kierunkowy wygląd szyb, listwy, kinkiet i lampy ogrodowe. Osobne suwaki mocy oraz wspólny wybór barwy. | To lokalne przybliżenia światła. Brakuje pełnej symulacji odbić i okluzji dla wszystkich możliwych projektów. Po zmianie geometrii garażu potrzebna jest ocena w dzień i nocą. |
| [Pogoda](MARCOWKI_ANDROID_1400.md) i [szczegóły](MARCOWKI_ANDROID_1404.md) | Czas telefonu, przybliżone pozycje Słońca i Księżyca, pogoda z wybranej stacji, śnieg na powierzchniach, barierka, animowany dym i oświetlenie kostki. | Odczyt pogody stacji wymaga sieci. Ręczna noc ma stały kierunek światła i fazę z daty. Dym jest efektem cząsteczkowym. Brakuje pomiaru 60 FPS na słabszym telefonie. |
| [Analizator B3](ETAP_B3.md) | Lokalny solver 2.48.0, odczyt rzutu i elewacji, dachy, lukarny, kominy i otwory. W poprzednim pomiarze powstało 12/12 modeli. | Przybliżony obrys w granicach ±6% uzyskano dla 8/12 domów, płytę dla 6/12. 63/200 otworów było założeniami. Te wyniki pochodzą z B3. W 1408 nie trenowano modelu ani nie przetwarzano ponownie zapieczętowanych projektów. |

## Weryfikacja

- Dla Marcówek sprawdziłem 17 etapów. Filtry całego domu, bez dachu i parteru zwróciły odpowiednio 130, 120 i 78 obiektów. Tylko pierwszy zostawił bryły dachu. Test dopasowania fasady sprawdza dodatkowo powiązanie pasa nad garażem ze ścianą.
- Lokalna próba geometrii objęła 135 zapisanych scen po 18 wariantów działki. To 2430 konfiguracji. Każdy spód miał 64 punkty na styku z trawnikiem i 1088 trójkątów. Nie wykryłem zdegenerowanych trójkątów ani rozminięcia mapy światła z żadnym ze 102 963 słupków. Dla każdej działki owalnej sprawdziłem 11 położeń bramy.
- Materiały przeszły kontrolę parametrów Filament. Osobno sprawdziłem logikę fragmentów materiału nieba w programowym OpenGL (llvmpipe). W każdej z czterech siatek po 289 próbek porównałem początek z chwilą 6,72 s. Zmieniło się 166 próbek chmury, 15 dalekiej kaskady i 214 bliskiej. Skała bez wody pozostała nieruchoma. Na granicy pętli 96 s próbki były identyczne. Ta kontrola nie pokazuje końcowej kompozycji w aplikacji.
- Testy kwoty obejmują przecinek na początku, nadmiarowe zera, precyzję groszy, cofanie, błędne znaki i granicę reprezentacji kwoty. Osobny test sprawdza kolejność progów ładowania i rezerwację końcowej części paska dla renderera.
- W 97 klasach testowych JVM znalazły się 802 testy. Przeszło 799, bez błędów. Pominięto trzy opcjonalne zadania generujące materiały porównawcze lub korzystające z zewnętrznych scen.
- Gradle zakończył kompilację APK, testów urządzeniowych oraz kontrolę Lint. Lint zgłosił 0 błędów i 14 ostrzeżeń, m.in. dla ikon i ustawień orientacji. Emulator 5570 był niedostępny. Testów dotykowych, zrzutów gotowej aplikacji i pomiarów FPS na Androidzie nie udało się wykonać.
- Lokalna próba JVM po zakończeniu kompilacji, mediana 17 pomiarów po rozgrzaniu, dała 34,3 ms na przygotowanie tła 256 i 9,8 ms dla 128. Tysiąc odczytów już przygotowanego tła zajęło odpowiednio 35 i 29 µs. Wynik dotyczy przygotowania mapy na komputerze. Koszt cieniowania chmur na GPU telefonu pozostaje do zmierzenia.

## Pakiet do instalacji

Plik `BuildApp-1408-arm64.apk` ma 54 256 361 bajtów. Wersja `0.1408.0-owner`, kod `1408`, pakiet `com.buildplan.preview`, architektura `arm64-v8a`. Certyfikat jest zgodny z podpisem 1407. Sprawdziłem integralność ZIP i obecność kodu klawiatury, postępu oraz zmian sceny w DEX. Spośród 39 plików w `assets` i `lib` zmieniły się trzy materiały Filament. Każdy jest identyczny z plikiem zapisanym w repozytorium.

Pełne pobranie z lokalnego serwera zwróciło HTTP 200 i identyczną sumę pliku. Żądanie zakresu 2048 bajtów zwróciło HTTP 206. Dostęp do prywatnego adresu z przeglądarki telefonu może wymagać zalogowania do tej samej sesji.

SHA-256 APK `1644702b206c7592487da32790aea80ed306b861c54b9be1d320f6c2abdf2918`
