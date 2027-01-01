# Android 1440 — spokojny ekran edycji, powierzchnia do powierzchni, symetria, trawa bez plam

OWNER: „trawa i ziemia ma dziwne plamy (…) nie chcę możliwości wpisywania koło strzałek (…) możliwość zsunięcia dolnego
panelu (…) brakuje przycisku snap (…) powierzchnia do powierzchni (…) wybór elementów, aby były symetryczne (…) kominy do dachu
muszą się również dopasowywać (…) sprawdź ponownie wydajność”.

## Ekran edycji

- Przy strzałkach nie ma już okienek z liczbami. Podczas ciągnięcia widać jedną liczbę przy palcu; znika sekundę po puszczeniu.
  Przy przesuwaniu widać też odległości do sąsiednich rzeczy.
- Dolny panel zsuwa się palcem (albo dotknięciem paska u góry) do samych zakładek Przesuń, Wymiary, Obróć, Wygląd. Zakładka
  zmienia uchwyty. „Wygląd” sam wysuwa panel, a po wyborze innej zakładki panel znów się chowa. Aplikacja to pamięta.
- Przycisk „Przyciągaj” stoi nad panelem. Przy zsuniętym panelu jest obok niego cofanie.

## Powierzchnia do powierzchni

- Koniec belki, który dochodzi do skośnego boku balkonu, płyty, tarasu albo ściany, jest docinany wzdłuż tego boku i przylega
  całą powierzchnią. Blacha na belce idzie za cięciem.
- Uchwyt łapie miejsce zetknięcia, a obrót łapie kierunek równoległy i prostopadły do skosu.
- Spody stropów i balkonów oraz boki belek też są liniami przyciągania.

## Symetria

- „Symetria” wśród działań zaznaczonego elementu, potem dotknięcie drugiego elementu tego samego rodzaju. Od tej chwili zmiana
  jednego zmienia lustrzanie drugi: okna i drzwi (także skośne i o własnym kształcie), okna dachowe, lukarny, kominy, słupy, belki.
- Ponowne dotknięcie „Symetria” rozłącza parę. Jeżeli drugi element nie może pójść za zmianą, zmiana nie wchodzi wcale.

## Kominy

Komin trzyma wysokość ponad dachem wokół siebie: po zmianie kąta, przesunięciu kalenicy i podniesieniu dachu wystaje tyle samo.

## Trawa i ziemia

- Proste krawędzie i wielokątne plamy brały się z generatora szumu. Liczył wartości wzorem, który na procesorze graficznym telefonu może
  dać inny wynik dla tego samego punktu po dwóch stronach granicy pola. Symulacja takiego przestawienia rozjeżdża 36 % punktów siatki.
  Teraz szum liczy się na liczbach całkowitych, tak samo na każdym układzie. Ta sama poprawka objęła śnieg, kurz, tynk, mur i deski.
- Ciemne „moro” z góry to były łaty koniczyny rysowane z daleka za mocno. Są teraz ledwie chłodniejsze od trawy, a listki widać z bliska.
- Nowa, generowana w kodzie mapa zróżnicowania (24 m, cztery warstwy) daje płynne przejścia zieleni zamiast kratki.
- Z daleka źdźbła nie świecą pojedynczo na żółto. Gołej ziemi na nierównościach jest dużo mniej.

## Wydajność

- Zatwierdzenie zmiany (szerokość okna na tyłach, mediana na komputerze): 121 ms w 1439, 85 ms w 1440. Bryły bez zmian nie są drugi raz
  łączone, spłaszczane ani spisywane. Plik wychodzi bajt w bajt taki sam jak liczony od zera; pilnuje tego test.
- Trawa: ziemia czyta dwie próbki gotowej mapy zamiast około pięciu szumów na piksel, źdźbła zamiast trzech szumów na wierzchołek.
- W spoczynku edycja nie przelicza już położenia okienek z liczbami co klatkę.
- Liczby są z komputera. Na telefonie nie były mierzone.

## Ściany w trakcie budowy

- Na etapach budowy, gdy elewacja jest skończona, a wnętrze surowe, na styku ścian było widać cienkie, przerywane jasne kreski.
  Ściany stykają się na tej samej linii, ale mają na niej inne wierzchołki; przez szczelinę cieńszą niż piksel widać było surowe czoło sąsiedniej ściany.
- Czoło ściany zewnętrznej dostaje teraz to samo wykończenie co elewacja (`masonry.mat`). Gotowy dom tych kresek nie miał.

## Sprawdzenia

- Silnik edycji: 396 testów zielonych, 9 pominiętych. Geometria i model: 217. Sceny domów na telefon: bez zmian co do bajtu. Typy: bez błędów.
- Aplikacja: 167 klas, 1403 testy, 0 błędów, 3 pominięte. Lint: 0 błędów, 83 ostrzeżenia (w 1439 były 82).
- Architektura: 339 zielonych i ta sama lista 19 znanych porażek co w 1439.
- Emulator: trawa z bliska i z góry, panel rozwinięty i zwinięty, przycisk „Przyciągaj”, wybór drugiego elementu, zmiana szerokości przy włączonej symetrii.
- Nie sprawdzono na fizycznym telefonie.
