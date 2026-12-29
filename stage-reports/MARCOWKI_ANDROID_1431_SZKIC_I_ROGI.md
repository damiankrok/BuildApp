# BuildApp 1431 · Dom ze szkicu, jeden dom poglądowy, rogi i kąty w edycji

OWNER: dom z samego szkicu albo z samego parteru, z dachem; w aplikacji tylko jeden dom poglądowy; edycja ma pozwalać obracać i pochylać elementy, łapać każdy róg okna osobno i łączyć wszystko na żywo.

## Dom ze szkicu i z rzutu
- „Dodaj dom” ma trzy drogi: narysuj szkic, wczytaj rzut ze zdjęcia, wklej link (na końcu).
- Szkic: obrys palcem albo gotowy kształt, ściany, drzwi, okna, schody, kolejne piętra. Ściany same się domykają.
- Zdjęcie rzutu: telefon odczytuje ściany, drzwi i okna z obrazu, bez internetu. Skala jest zgadywana z szerokości drzwi, więc aplikacja prosi o długość jednej ściany i dopasowuje do niej resztę.
- Dach: dwuspadowy, kopertowy, jednospadowy albo płaski, z nachyleniem i kierunkiem kalenicy. Aplikacja proponuje układ sama. Okna dachowe i lukarny dodaje się w edycji.

## Jeden dom poglądowy i strony projektów
- W aplikacji został jeden dom. Pozostałe są tylko w testach.
- Link: jedna strona na jedno dotknięcie. Gdy strona zastrzega się przed automatycznym odczytem albo go blokuje, aplikacja prosi o zrzut ekranu.
- Przy dodawaniu domu: „Model do własnego użytku. Do budowy potrzebujesz kupionego projektu lub zgody autora.” Arkusze PDF i DXF mają dopisek „szkic poglądowy, nie projekt budowlany” i źródło.

## Edycja
- **Rogi domu.** Złapany róg ciągnie obie ściany, a stropy, pokoje, taras i ścianki działowe idą za nim. Działa w 3D („Rogi”) i z góry („Przesuń rogi”). Róg przyciąga do kąta prostego.
- **Obracanie ścian zewnętrznych.** Gdy dach by nie sięgnął, powiększa się razem ze ścianą.
- **Okna z własnymi rogami.** Trójkąt, trapez, domek, ośmiokąt albo kształt własny: każdy róg i każda krawędź osobno. Dziura w ścianie, rama, szyba i elewacja są cięte do tego kształtu. Takie okno się nie otwiera.
- **Słupy i belki.** Obrót o dowolny kąt; słup można pochylić do 40° i nadal kończy się równo pod tym, co niesie.
- **Na żywo.** Także w widoku 3D pod palcem zmienia się prawdziwy dom, a nie same linie. Dach i zadaszony taras są do puszczenia palca pokazane liniami. Przy przeszkodzie dom zatrzymuje się na ostatnim dobrym miejscu.

## Czego nie ma
- Pochylania ścian i zaokrąglonych narożników. Ściany łączą się pod każdym kątem bez szpary, ale na ostro.
- Ściana, która trzyma balkon, nie obraca się. W domu poglądowym dotyczy to obu szczytów: ich rogi można przesuwać w głąb, ale nie na boki. Ściana podzielona na części nie zgina się w miejscu podziału.
- Przy domach o złożonym dachu część rogów odmawia ruchu, bo dach nie umie pójść za nimi.
- Rzut ze zdjęcia: puste lub kreskowane ściany i zdjęcia robione pod kątem nie są rozpoznawane. Wtedy zostaje obrys do ręcznego dopasowania.

## Sprawdzenie
- Testy Androida: 1320, 0 błędów, 4 pominięte. Lint: 0 błędów, 78 ostrzeżeń (było 74). Pierwszy przebieg wykrył, że wczytanie zdjęcia rzutu przerwałoby aplikację na Androidzie 8; poprawione.
- Silnik edycji: 209 testów, 0 błędów, 9 pominiętych. Na sześciu domach testowych każdy uchwyt przesunięty do końca, każdy wybór i każda akcja; żaden dom nie wyszedł zepsuty.
- Rogi i obroty: 418 prób na sześciu domach, 149 przyjętych. Reszta odmówiona z podaniem przyczyny, w tym duże ruchy o 1,5 m i 20°. Po żadnym przyjętym ruchu dom nie został otwarty.
- Model, geometria i sceny: wszystkie testy przeszły, zapisane sceny są bajt w bajt takie same.
- Testy architektury: 20 błędów, wszystkie sprzed tej wersji (było 21).
- Analizator: 1079 testów przeszło, 1 nie; ten sam co w 1430.
- APK: numer 1431, SDK 36, podpis jak w poprzednich wydaniach, wszystkie biblioteki 16 KB, w środku jeden dom.
- Na telefonie nie sprawdzono niczego: ta maszyna nie ma emulatora. Dotyczy to też płynności ruchu na żywo w 3D i odczytu prawdziwych zdjęć z aparatu.
