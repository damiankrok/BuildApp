# Trzy widoki statystyk w BuildApp v9

13 grudnia 2026 · Android · `codex/statystyki-przekroj` · baza `da7552a`

**Na co dzień polecam „Koło”.** Wykres pozostaje na miejscu podczas obracania domu. Przełącznik u góry pozwala porównać trzy widoki dla tego samego pomieszczenia i podziału kosztów. Aplikacja zapamiętuje ostatni wybór.

![To samo pomieszczenie i ta sama kwota 32 000 zł w trybach Model, Koło i Lista](artifacts/statystyki-v9/porownanie.jpg)

Na podglądach widać interfejs Compose z przykładowymi kwotami. Test odtwarza rzut z geometrii projektu Marcówki w uproszczonej grafice. Wygląd domu, oświetlenia i szkła na telefonie będzie się różnić.

| Widok | Kiedy się przydaje | Co warto sprawdzić |
| --- | --- | --- |
| Model | Gdy ważne jest położenie wydatku. Wykres leży obok domu lub na podłodze pokoju. | Po obrocie kamery linie prowadzą od wycinków do procentów. Gdy brakuje miejsca, pełne nazwy i kwoty pozostają w panelu. |
| Koło | Gdy chcesz rozpoznać największy wydatek. Jego nazwę i procent widać w środku wykresu. | W pokazanym pokoju podłogi to 13 400 z 32 000 zł, czyli 41,9%. Dotknij wycinka albo wiersza, żeby zobaczyć wpisy. |
| Lista | Gdy chcesz porównać wiele kategorii, także te najmniejsze. | Każdy pasek pokazuje udział w sumie. Wszystkie kategorie są osobno, bez grupowania. |

Przy więcej niż sześciu pozycjach oba koła pokazują pięć największych oraz grupę „Pozostałe”. Dotknięcie tej grupy rozwija szczegóły. Kwoty zachowują dokładność do grosza. Procenty są zaokrąglane niezależnie, więc suma etykiet może nieznacznie różnić się od 100%.

## Zmiana pokoju

![Parter z kwotami, wybór pokoju z miniaturami i wydatki łazienki](artifacts/statystyki-v9/pokoje.jpg)

- Na piętrze dotknij podłogi pokoju. Miętowy obrys pokazuje aktualny wybór. W trybach Koło i Lista na planie pojawiają się kwoty tam, gdzie jest na nie miejsce. Pełne zestawienie otwiera się po dotknięciu nazwy lub sumy.
- W pokoju użyj strzałki albo przesuń palcem po nagłówku z nazwą i kwotą. Oba gesty przełączają pokoje tego piętra. Gesty na samym modelu wciąż sterują kamerą.
- Aby przeskoczyć od razu do konkretnego pokoju na dowolnym piętrze, dotknij nazwy i wybierz wiersz z miniaturą planu. Piętro pod nazwą odróżnia pomieszczenia o tej samej nazwie.
- Dotknij aktywnego piętra u góry, żeby wrócić do jego podsumowania. Przycisk Wstecz prowadzi od wpisów do wykresu, następnie z pokoju na piętro i do całego domu.
- Wybór kategorii i przycisk „+” przy wpisach podpowiadają kategorię i miejsce nowego wydatku. W pustej księdze można włączyć dane przykładowe. Dodawanie i edycja są wtedy wyłączone.

Koszty wspólne piętra nie są automatycznie rozdzielane na pokoje. W przykładzie 46 720 zł przypisano pokojom, a 41 000 zł całej kondygnacji. Stąd suma parteru 87 720 zł. Podział „Miejsca” pozwala to sprawdzić. Zasady rozliczenia i zapis księgi pozostały takie jak w v8.

## Ekran poziomy i mniejsze telefony

![Boczny panel w układzie poziomym, widok pokoju i parteru](artifacts/statystyki-v9/poziomo.jpg)

Na szerokim ekranie zestawienie przechodzi na prawą stronę. Kamera uwzględnia rzeczywisty rozmiar panelu. Na wąskim ekranie listę można przewinąć, a przy dużej czcionce koło trafia nad listę. Przejście między pokojami na tym samym piętrze korzysta z już odsłoniętej geometrii i nie uruchamia ponownie rozbiórki dachu.

## Weryfikacja

- Z 707 testów JVM przeszły 704, w tym 7 nowych testów układu i obsługi wykresów. Pominięto 3 zadania przygotowujące zewnętrzne sceny i podglądy. Brak błędów. W katalogu `apps/android` wykonano `gradle --offline -PvisualReview=glass -PpreviewVersionCode=9 -PlocalAnalyzer=false :app:testDebugUnitTest :app:assembleDebug`.
- W dodatkowym lokalnym teście Robolectric (API 35) wyrenderowano trzy tryby dla piętra i pokoju przy 360 × 720, 412 × 892 oraz 844 × 390 dp. Na ekranie 412 × 892 dp sprawdzono strzałkę, gest w przeciwnym kierunku, przełączenie widoku, otwarcie i zamknięcie wyboru, wybór łazienki, powrót na piętro i otwarcie wpisów z koła. Sprawdzono też trafienie w wycinek na modelu przez przeliczenie punktu z kamery oraz przekazanie pokoju i kategorii do formularza.
- Testy pomogły wykryć nieaktualną zawartość panelu po zmianie pokoju i gubienie stanu okna wyboru po zmianie widoku. Oba przypadki poprawiono i odtworzono ponownie.
- Test renderowania używał uproszczonego tła bez silnika Filament. Płynność na S25 Ultra, wygląd na docelowym GPU i instalacja aktualizacji na telefonie pozostają do sprawdzenia.
- APK ARM64 w wariancie testowym `visualglass`, bez lokalnego analizatora. Kod wersji 9. Weryfikacja podpisu przeszła poprawnie. Identyfikator pakietu i certyfikat są takie jak w v8. Sprawdzono zgodność wszystkich 19 plików w katalogu `assets` z v8.

SHA-256 pliku `BuildApp-statystyki-v9.apk` wynosi `9fb00e807b43fd432818356e6432b5db6667bf285e83c66b5475cb9280c7547c`.
