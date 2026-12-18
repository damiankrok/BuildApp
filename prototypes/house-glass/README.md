# Marcówki · dom w trybie kinowym

Oddzielny prototyp układu, oświetlenia i sterowania dla jednego modelu pokazowego. Wykorzystuje scenę Marcówek, znak domu i krój Barlow z projektu Android. Przeglądarka oraz osobne APK wyświetlają tę samą scenę WebGL 2. Aplikacja używa własnego identyfikatora `com.buildplan.marcowkipreview`. Nie aktualizuje BuildApp, nie czyta jego danych i nie zapisuje próbnych wpisów po zamknięciu.

![Zmierzch, deszcz nocą i wykres na podłodze salonu](preview.jpg)

## Jak sprawdzić

- Przeciągnij dom, żeby go obrócić. Zmień zbliżenie dwoma palcami lub kółkiem myszy. Przycisk w prawym górnym rogu przywraca kadr.
- Dotknij logo. Przełączaj Model, Kinowy i Makietę. „Ruch w tle” steruje animacją dymu i opadów. Prototyp uwzględnia ograniczenie ruchu w systemie.
- Dotknij „Zmierzch”. Porównaj dzień, zmierzch i noc oraz pięć wariantów pogody. „Telefon” bez stacji używa lokalnej godziny i przybliżonych przedziałów dnia. Wybranie stacji włącza automatyczną porę dnia na podstawie zegara i przybliżonej wysokości słońca w miejscu stacji. Można nadal zmienić samo światło.
- Otwórz „Statystyki”, wybierz piętro i dotknij podłogi lub kwoty. Mniejsze pokoje mają kropki. W panelu można wybrać pokój z listy albo użyć strzałek. Wykres ma punkt zaczepienia na podłodze i etykiety ekranowe. Dotknięcie etykiety lub kategorii otwiera wpisy.
- Dodaj próbny koszt. Możesz go edytować z poziomu wpisów w danej kategorii. Koszty wspólne piętra i domu są liczone osobno od pokoi. Kwoty, krótkie nazwy i rozmieszczenie podpisów to dane demonstracyjne.

## Dane i prywatność

Przy starcie widać ręczny zmierzch. Samo otwarcie sceny nie uruchamia lokalizacji ani pobierania pogody. Miasto można wybrać bez uprawnienia. „W pobliżu” jednorazowo dopasowuje najbliższą z 15 polskich stacji w promieniu do 100 km. Android prosi o przybliżoną lokalizację. Dopasowanie następuje na urządzeniu. Żądanie odczytu zawiera kod stacji, bez współrzędnych telefonu.

Źródłem są [publiczne pliki METAR NOAA](https://tgftp.nws.noaa.gov/data/observations/metar/stations/). Android pobiera je bezpośrednio, a podgląd WWW korzysta z przekaźnika na własnym serwerze. To warunki w miejscu pomiaru, które mogą się różnić od pogody na działce. W aktywnym trybie kinowym odświeżenie następuje co około 20 minut. Obserwacje starsze niż dwie godziny są odrzucane. W razie braku odczytu jest komunikat i neutralne zachmurzenie. Ręczne tryby działają bez sieci. Systemowy widżet pogody i powiadomienia pozostają poza zakresem prototypu.

## Uruchomienie ze źródeł

Polecenia wykonaj z głównego katalogu repozytorium po instalacji zależności projektu. Wskaż katalog wynikowy poza repozytorium.

```bash
node prototypes/house-glass/build.cjs "$OUT/index.html"
node --test prototypes/house-glass/weather.test.mjs
CHROMIUM=/usr/bin/chromium node prototypes/house-glass/check.cjs "$OUT/index.html"
bash prototypes/house-glass/android/build.sh "$OUT/android"
```

Skrypt Android wymaga JDK, zmiennej `ANDROID_HOME`, platformy 35 oraz Build Tools 34.0.0. Używa osobnego podpisu testowego w katalogu wynikowym. APK wymaga Androida 11 lub nowszego i aktualnego Android System WebView z WebGL 2. Nie dodawaj klucza ani wynikowego APK do repozytorium.

Wersja WWW wymaga HTTPS dla lokalizacji. Dla automatycznej pogody serwer musi obsłużyć `GET /metar/EPWA.TXT` i analogiczne ścieżki dla pozostałych stacji. Funkcja `serve_report(handler, path, body)` z `metar.py` współpracuje z `BaseHTTPRequestHandler`. Przyjmuje ścieżkę bez parametrów i flagę wysyłania treści. Sprawdza listę stacji, ogranicza rozmiar i czas żądania oraz buforuje pomiary.

## Co zweryfikowano

- Testy analizatora METAR, wyboru stacji i pory dnia oraz test interakcji w Chromium z programowym WebGL. Test interakcji symuluje odpowiedzi lokalizacji i stacji. Zrzuty powyżej pochodzą z przeglądarki.
- Osobno sprawdzono prawdziwy odczyt Warszawa-Okęcie, podpis APK i zgodność sceny w APK z HTML.
- Scena grupuje stałą geometrię według materiału. Światło okien i lamp to przybliżone strefy w shaderze dopasowane do Marcówek. Mapa cieni pozostaje stała podczas obrotu kamery. Opady wykorzystują jeden obiekt GPU dla aktywnego typu. W spoczynku rzut piętra nie potrzebuje kolejnych klatek.
- Do sprawdzenia na urządzeniu pozostają działanie WebView, odczyt po przyznaniu uprawnienia oraz płynność i zużycie energii. Wdrożenie w docelowym rendererze Filament wymaga osobnego etapu. Prototyp nie jest pomiarem wydajności BuildApp.
