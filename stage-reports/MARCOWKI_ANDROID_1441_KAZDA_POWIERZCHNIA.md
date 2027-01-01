# Android 1441 — każdy wymiar ma uchwyt, każda płaszczyzna daje się złapać, gizmo zawsze całe

OWNER: „Dlaczego nie wszystkie wymiary mają zawsze UI do edycji (…) mogę rozciągnąć tylko w jednym kierunku, ale wpisując pod spodem
wymiar mogę w dowolnym (…) dopasowywanie przy rozciąganiu działa, ale tylko jak cała powierzchnia może przylgnąć (…) aplikacja powinna po
zmianie przeliczyć obszar tak, aby można było wybrać i edytować każdą powierzchnię płaską, nawet nowo powstałą (…) gizmo nie zawsze się całe
pokazuje, zrób gizmo jak w Blenderze lub UE5, tak można np. złapać dwie strony naraz (…) zrób analizę tych problemów i napraw”.

## Analiza

| Co było widać | Przyczyna |
|---|---|
| Wymiar w panelu jest, a uchwytu nie ma | Silnik opisuje uchwyty osobno dla każdego rodzaju elementu. Przegląd całego domu pokazał braki: wysokość belki (a przy cienkiej i skośnej także głębokość), boki słupa, grubość ściany, dachu, balkonu, zadaszenia i przegrody, wysokość kondygnacji, spód ściany ramy, grubość pasa ramy |
| Belka staje, gdy róg dotknie balkonu | Dopasowanie wymagało, żeby oba rogi i środek czoła belki trafiały w bok balkonu. Gdy choć jeden wystawał, bok był pomijany |
| Nie da się dotknąć trójkąta pod ścianą ramy | Ściana ramy nie miała liczby mówiącej, jak nisko schodzi, a jej obrys obejmował tylko front. Spodu nie było ani czym zaznaczyć, ani czym pociągnąć |
| Widać tylko dwie strzałki | Kierunek, w którym element ma dwa wolne końce, był pomijany. Gizmo mogło też wychodzić ramionami poza obraz |

## Co się zmieniło

- **Uchwyty.** Każda długość z panelu „Wymiary” ma uchwyt na modelu. Belka ma wszystkie sześć stron, w panelu dostała też długość.
- **Częściowy styk.** Wystarczą dwa centymetry wspólnego odcinka. Czoło belki jest cięte wzdłuż boku, więc część, która wystaje obok balkonu,
  kończy się w tej samej płaszczyźnie.
- **Płaszczyzna pod palcem.** Dotknięta płaska powierzchnia podświetla się i dostaje własną strzałkę w miejscu dotknięcia. Aplikacja czyta ją
  z bryły narysowanej w tej chwili i szuka jej na nowo po każdej zmianie, więc nowo powstała powierzchnia działa jak każda inna.
- **Ząb obok balkonu.** Spód ściany ramy ciągnie się w dół albo w górę i zatrzymuje na spodzie lub wierzchu balkonu. Resztka balkonu, która stała
  w miejscu ramy, ustępuje, a balustrada się skraca. Ściana stojąca na drodze zatrzymuje ruch.
- **Gizmo.** Trzy kierunki są zawsze. Kwadrat między dwiema strzałkami ciągnie w obu kierunkach naraz, przy przesuwaniu i przy wymiarach. Kierunek,
  w którym element nie może iść, jest bladym kikutem. Całe gizmo mieści się w obrazie. Kolor
  kierunku jest ten sam na każdym elemencie: czerwony wzdłuż frontu, zielony w głąb, niebieski w górę. Wcześniej zależał od kolejności uchwytów.

## Znalezione przy okazji

Test sesji wykrył wyścig w stanie ekranu edycji: pięć wartości liczonych jedna z drugiej mogło przy chwyceniu uchwytu pochodzić z różnych chwil,
co kończyło się wyjątkiem. Są teraz liczone razem.

## Granice

- Boki balkonu stojące między ścianami ramy nie mają strzałki: nie mają dokąd iść. Skośny wierzch ramy idzie za dachem.
- Boki płaskiego dachu nad garażem idą za ścianami pod nim.
- Szyby i ramy okien i drzwi siedzą w ścianie; w głąb idą razem z nią.
- Cienkie przerywane kreski na ścianach na etapie budowy (opisane w 1440) nadal nie mają ustalonej przyczyny.

## Sprawdzenia

- Silnik edycji: 403 testy zielone, 9 pominiętych. Nowy test przechodzi po domu i nie przepuszcza wymiaru bez uchwytu ani płaskiej
  powierzchni, której nic nie ciągnie. Bryły, model i scena: 437. Kontrola typów bez błędów.
- Android: 167 klas, 1409 testów, 0 błędów, 3 pominięte. Lint: 0 błędów, 83 ostrzeżenia, tyle samo co w 1440.
- Architektura: 339 zielonych i te same 19 znanych niepowodzeń co w 1440.
- Emulator: gizmo belki i ściany ramy, spód ściany ramy dotknięty palcem. Sprzętu OWNER-a tu nie ma, więc płynność na telefonie
  nie była mierzona.
