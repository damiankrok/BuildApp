# BuildApp 1428 · Rzut do rysowania palcem i pliki dla projektanta

OWNER: ręczna edycja ma być łatwiejsza, żeby znaleziony projekt dało się dowolnie dopasować, zanim pójdzie się do projektanta, i nie płacić za zbyt wiele poprawek.

## Rzut (`ui/edit/EditPlanView.kt`, `packages/editing/src/plan-view.ts`)
- W edycji domu jest przełącznik „Dom 3D | Rzut”. Rzut pokazuje jedno piętro na cały ekran; piętra wybiera się u góry. Aplikacja pamięta wybór, na początku jest 3D.
- Ścianę, okno albo drzwi łapie się i przesuwa jednym ruchem. Podczas ruchu pokoje po obu stronach pokazują nowy metraż, a obok przekreślony poprzedni.
- Pokój po dotknięciu ma metraż, szerokość i głębokość do wpisania oraz uchwyt na każdym boku. Aplikacja sama wybiera ścianę do przesunięcia, najpierw działową.
- Nową ściankę rysuje się jednym pociągnięciem. Okno i drzwi prowadzi się palcem po ścianie i widać je, zanim się puści palec.
- Pomarańczowa przerywana linia to ściany z projektu przed zmianą. „Nazwij” zmienia nazwę pokoju.
- Dach, lukarny, balkony i wysokości edytuje się nadal na domu 3D.

## Zmiany (`packages/editing/src/changes.ts`, `ui/edit/EditBar.kt`)
- „Zmiany” to lista różnic między domem a projektem: pokoje, ściany, okna i drzwi, reszta. Każda ma wartość przed i po; dotknięcie wiersza wybiera element.
- „O to zapytaj projektanta” podpowiada tematy: obrys domu, ściana, która może nieść strop, nadproże, dach, wysokość, schody, komin. To pytania, nie ocena bezpieczeństwa ani przepisów.

## Dla projektanta (`ui/edit/PlanSheets.kt`, `ui/edit/PlanDxf.kt`)
- „Wyślij projektantowi” otwiera zwykłe udostępnianie z dwoma plikami. PDF: każde piętro w skali na A4, z wymiarami, metrażami, wielkością okien i listą zmian. DXF: ten sam rysunek do programu CAD, w metrach, z warstwami.
- Na każdej stronie PDF jest dopisek, że to szkic do rozmowy, a nie projekt budowlany.

## Czego nie ma
- Trzy z sześciu domów nie mają w modelu podziału na pokoje ani na kondygnacje. Na ich rzucie są ściany, okna i drzwi, bez metraży, a okna piętra zmienia się na domu 3D.
- W domu w Bakopach pięciu odcinków ścian zewnętrznych nie da się przesunąć w bok, tylko wydłużyć lub skrócić.
- Nie ma kilku wariantów domu obok siebie.

## Sprawdzenie
- Testy Androida: 1291, 0 błędów, 4 pominięte. Lint: 0 błędów, 50 ostrzeżeń. Testy silnika edycji: 129 przeszło, 9 pominiętych (domy bez pokoi).
- Prawdziwy silnik na sześciu domach: podgląd zmiany na rzucie jest taki sam jak rzut po zmianie, lista zmian po dostarczeniu jest pusta.
- Arkusze obejrzano jako obraz z tych samych kształtów, z których powstaje PDF. Pliki DXF sześciu domów czyta biblioteka ezdxf bez błędów; w programie CAD ich nie otwierano.
- Ekranu „Rzut”, strony „Zmiany”, pliku PDF z telefonu ani wysyłania nie uruchomiono: ta maszyna nie ma emulatora. Płynności na telefonie nie oceniano.
