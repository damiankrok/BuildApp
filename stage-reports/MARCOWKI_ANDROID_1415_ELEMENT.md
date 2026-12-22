# 1415 — panel elementu domu po przytrzymaniu

Uwaga właściciela: komunikaty z nazwą wyskakujące po dotknięciu elementu są brzydkie; nazwa i wymiary mają pojawiać
się dopiero po przytrzymaniu, w ładnym panelu spójnym z resztą.

## Co jest teraz

- **Dotknięcie nic nie pisze i nic nie zaznacza.** Drzwi, okna i brama garażowa dalej się otwierają, lampy świecą,
  dachówka faluje, reszta lekko drga. Dwa szybkie dotknięcia przybliżają element; już go nie izolują, bo bez napisów nie
  byłoby widać, jak z tego wyjść. Pigułka i stary arkusz „Szczegóły” zniknęły.
- **Przytrzymanie** (systemowy czas długiego naciśnięcia) otwiera panel. Szkło wyrasta spod palca na swoje miejsce
  i tam wraca; jeśli dom się w tym czasie obrócił, wraca do elementu. Element dostaje cienki jasny obrys, bez zmiany
  koloru. Ruch palca lub drugi palec odwołuje przytrzymanie, a uniesienie palca nie jest dotknięciem.
- **Zamykanie:** X, „wstecz” albo dotknięcie obok. Przytrzymanie innego elementu wymienia treść w tym samym szkle.
- **Treść:** nazwa i kondygnacja; rysunek z liniami wymiarowymi (widok z przodu albo rzut); do trzech liczb obok
  (grubość, powierzchnia, bez otworów, kąt, połać, parapet, stopnie); materiał i etap w jednym wierszu; przyciski
  „Pokaż z bliska”, „Tylko to” / „Pokaż wszystko”, „Otwórz” / „Zamknij”, dla pokoju „Koszty” i „Nazwij”.
- **Dane techniczne** zostały, ale zwinięte na samym końcu: skąd to wiadomo, pewność, źródło, nazwa i numer w modelu.
  Liczba trójkątów, części, powiązania i surowe dane eksportu wypadły z ekranu.
- **Płot i trawnik** działają jak dotąd. Nowe: gdy ściana stoi przed dalekim płotem, przytrzymanie dotyczy ściany;
  wcześniej otwierało edytor płotu przez dom.
- **TalkBack:** akcja „Wymiary elementu na środku widoku”.

## Skąd liczby

Wymiary są mierzone wzdłuż własnych osi elementu, nie po pudełku świata, więc ściana pod kątem i okno dachowe mają
prawdziwą długość. Liczba z projektu ma pierwszeństwo, jeśli bryła ją potwierdza; ściana ścięta dachem pokazuje swoją
wysokość, a nie wysokość kondygnacji. Każda wielkość pada raz. Powierzchnia ściany jest iloczynem pokazanych liczb,
a „bez otworów” pojawia się tylko wtedy, gdy ściana i otwory się bilansują.

## Sprawdzone

- Pełne testy JVM: 943, 0 błędów, 3 pominięte (w tym 18 nowych: wymiary, gest, położenie szkła, obrys); lint: 0 błędów, 44 ostrzeżenia, żadne w plikach panelu; testy urządzeniowe się kompilują.
- Testy wymiarów przechodzą po wszystkich 135 domach z rejestru; obrys sprawdzono na dwóch.
- Sam panel narysowano poza telefonem (Compose na JVM, tło zastępcze): pion, poziom, czcionka 1,3, dzień i noc,
  otwarcie, zmiana elementu, zamknięcie, izolacja. Tam też sprawdzono sam gest: dotknięcie, przytrzymanie, przesunięcie
  i drugi palec.

## Niesprawdzone

- **Nic na emulatorze ani telefonie:** wybór elementu przez renderer, obrys na prawdziwym domu, żywe szkło, haptyka,
  płynność i odsuwanie się domu spod panelu. Testy urządzeniowe są poprawione i kompilują się, ale nie były uruchomione.
- Przycisk „Otwórz” / „Zamknij” nie był narysowany: w scenie testowej okna się nie otwierają.

## Znane braki

- Obrys rysuje też krawędzie zasłonięte przez inne ściany.
- „Nazwij” otwiera dotychczasowe okno z systemową klawiaturą.
- Wejście kamerą do pokoju istnieje w kodzie, ale już wcześniej nic w interfejsie go nie wywoływało; nie dodano go.
- W poziomie na telefonie „Dane techniczne” trzeba dosunąć palcem.
- Skrajne ściany są na rysunku krótsze nawet o dwie grubości muru (narożnik należy do sąsiedniej ściany); podana długość
  jest z projektu.
