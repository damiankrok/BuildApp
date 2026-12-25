# BuildApp 1423 · Złącza dachu: jaskółki, kominy, okna dachowe, okapy

OWNER (z telefonu, dwa zrzuty kosza): „Połączenia jaskółek są słabe … powinny być jak prawdziwe połączenia … modułowe, że nieważne gdzie będzie jaskółka … i sprawdź przypadki innych elementów”.

## Co było źle

1. Dachówka, która nie mieściła się w całości przy koszu, była skracana w prostokąt albo pomijana. Stąd poszarpany brzeg, ciemne dziury i brak całej dachówki w narożniku.
2. Blacha w koszu była w modelu, ale jej ścianki patrzyły do środka, więc z góry nie było jej widać.
3. Jaskółka nie miała obróbek: boki, przód, koniec kalenicy i okap kończyły się gołym stykiem.

## Co jest teraz

**Dachówki** (`presentation/RoofCover.kt`, `PlaneClip.kt`). Dachówka na linii jest cięta dokładnie na tej linii: przy koszu, grzbiecie, otworze, kominie i oknie dachowym. Kawałek zachowuje kształt, środek i numer całej dachówki, więc w fali rusza się jak jedna. Krawędź cięcia ma ściankę do blachy. Kosz zostaje otwarty na 6 cm z każdej strony i widać w nim blachę.

**Blachy** (`packages/geometry/src/roof-flashing.ts`, `roof-assembly.ts`), liczone z samych powierzchni, które się stykają, bez wiedzy o typie jaskółki i miejscu:

- pas wokół tego, co stoi w dachu: leży na dachówkach, brzeg ma zagięty w dół, a przy ścianie wywinięty w górę; narożniki są docięte pod kątem. Przy jaskółce to boki i fartuch pod oknem, przy kominie cztery strony, także na kalenicy;
- blacha kosza po obu połaciach, z końcami dociętymi do okapu i kalenicy; nad jaskółką blachy obu koszy się spotykają;
- gąsior jaskółki wchodzi pod dachówki dachu głównego;
- blacha pod końcami dachówek wzdłuż okapów, także okapów domu;
- płaska jaskółka ma blachę na całym wierzchu.

## Audyt innych połączeń

Obejrzane na sześciu domach z własną geometrią oraz na dodanych jaskółkach (dwuspadowe wąskie i szerokie, pulpitowa, płaska; obie połacie, oba końce, tuż przy kominie i pod kalenicą). Poprawione przy okazji:

- belka pod jaskółką przechodziła przez sąsiednie okno dachowe; teraz urywa się przy każdym otworze;
- po dodaniu jaskółki pod oknem dachowym robiła się szczelina z widocznymi łatami;
- jaskółka z domu wczytanego wcześniej nie dostawała obróbek, jeśli zapis dachu jej nie wymieniał;
- kominy i okapy nie miały obróbki na żadnym domu.

Bez usterek: balkony i balustrady przy ścianie, dach garażu w attyce, taras przy ścianie, kosze dachu w kształcie L.

## Czego nie ma

- Dwa starsze domy (Rukoli, Werbenach) mają dachy bez opisu konstrukcji. Dachówki są tam docięte, ale blach i gąsiorów nie ma.
- Jaskółki typu „wole oko” nie da się dodać w edytorze, więc jej złączy nie sprawdziłem na obrazie.
- Wymiary blach (pas 11 cm, fartuch 16 cm, wywinięcie 10 cm) są założeniem do wyświetlania, nie danymi projektu.

## Sprawdzone

- `packages/editing/test/dormer-joints.test.ts`: pięć jaskółek w różnych miejscach; blacha na całej długości boków i przodu, w każdym koszu po obu stronach, każda bryła zamknięta, żadna belka nie przecina otworu.
- `DormerRoofTest`: siatka co 7–8 cm po całym dachu; nad każdym miejscem leży dachówka, poza korytem kosza.
- Zapisany, zmieniony dom przelicza się po aktualizacji sam: hash sceny domu się zmienił, więc stary wynik nie jest używany (`EditFiles.standing`). Silnik wyjęty z APK przeliczył zapis z wersji 1422 (pięć zmian, w tym jaskółka) bez pominięcia żadnej.
- Emulator: dom z tą jaskółką obejrzany w aplikacji. Wbudowany silnik na emulatorze nie działa, więc wynik przeliczenia został wgrany ręcznie; samego przeliczenia na telefonie nie sprawdziłem.
- Android: 1253 testy, trzy porównywały ze starymi liczbami (skrót sceny, liczba kawałków blachy); po poprawieniu przechodzą. Lint: 0 błędów, 49 ostrzeżeń.
- Silnik: 29 testów nie przechodzi tak samo jak w 1422 (przestarzałe zapisy porównawcze i stare reguły o źródłach Androida); żaden nie dotyczy tej zmiany.
