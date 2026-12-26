# BuildApp 1425 · Stropy lane, statystyki w 3D, przykładowa budowa i „Jak rósł dom”

OWNER: „Zrób strop lany … nie widzę przykładowych statystyk, aby zobaczyć, jak działa … może te koła statystyk na podłogach to w 3D bardziej zrób, zrób ask the council, chciałbym, aby to było nowoczesne i aby był taki hook, że użytkownik chce wrócić do aplikacji.”
Potem, ze zdjęciem: „To mniej więcej strop lany pod dachem, zamiast samych listewek, wtedy też jest miejsce na poddaszu nad piętrem.”

## Stropy (`presentation/FloorCast.kt`, `presentation/RoofSlab.kt`)

- **Między kondygnacjami**: stemple i belki, deski z otworem na schody, siatka i wieniec, potem beton. Ściany piętra stają dopiero na gotowym stropie (nowa faza `UPPER_WALLS`).
- **Pod dachem**: jedna płyta idzie po skosach, a u góry przechodzi w płaski strop; nad nim jest strych. Krokwie i dachówki leżą na betonie. Nowa faza `ROOF_SLAB`: „strop lany pod dachem”.
- Płyta jest liczona z połaci dachu, który stoi w modelu, przycięta do ścian zewnętrznych, z otworem na każde okno dachowe i komin. Działa dla każdego domu z dachem spadzistym; dach płaski jej nie dostaje.
- Ścianki działowe piętra w stanie surowym kończą się pod płytą.
- W Marcówkach płaska część leży 3,25 m nad podłogą piętra, bo niżej przecięłaby okna szczytowe. Na strychu zostaje ok. 1,1 m w kalenicy i 33 m² podłogi (ta wysokość jest tylko pośrodku).
- Koszt z kategorii „strop” z nazwą zawierającą „dach”, „poddasze”, „skos” lub „strych” stawia ten strop.
- Grubość płyty (18 cm), wysokość, zbrojenie i stemple to założenia wyświetlania, nie projekt konstrukcji. Płyta nie jest jeszcze elementem edytowalnym.

## Rada: trzy głosy

| Głos | Co radził | Co z tego weszło |
|---|---|---|
| Czytelność danych | pierścień jako bryła, wycinki **równej wysokości** (inaczej pieniądze liczą się dwa razy); pokoje jako bryły, wysokość = zł/m², więc objętość = kwota | weszło |
| Powroty | nie sam pierścień przyciąga, tylko „mój dom się zmienił”: kronika budowy po miesiącach; bez serii dni, odznak, ponagleń i prognoz | weszło „Jak rósł dom” |
| Sceptyk | statystyki są schowane pod przytrzymaniem; wyciąć „od ostatniej wizyty”; napisać, ile kosztów przypisano do pokoi i że historia idzie według dat; zaliczka nie stawia ścian | weszło w całości |

Odrzucone: usunięcie małego przekroju domu i listy wpisów (przekrój to wcześniejsze życzenie OWNER-a), „od ostatniej wizyty”.

## Statystyki

- Pod kwotą są widoczne przyciski **Statystyki** i **Jak rósł dom**. Przytrzymanie kwoty działa dalej.
- **Pierścień** stoi na trawniku jako bryła z cieniem; dotknięty wycinek się unosi, reszta blednie.
- **Piętro**: pokoje z kosztami są bryłami; im wyższa i ciemniejsza, tym droższy metr. Na etykiecie najpierw kwota, pod nią zł/m². Dotknięcie bryły otwiera pokój. Przy mniej niż dwóch pokojach z kosztami brył nie ma.
- Panel: suma, bieżący miesiąc, przełącznik Kategorie / Etapy / Miejsca / Rodzaje, siedem największych pozycji. Wiersz miejsca prowadzi do tego miejsca, pozostałe do wpisów.

## Przykładowa budowa (`costs/SampleBuild.kt`)

- „Zobacz na przykładzie” (przy pustej księdze pod kwotą, potem na dole statystyk): 43 zmyślone koszty z 15 miesięcy na otwartym domu.
- Tylko w pamięci, nic nie jest zapisywane. Cały czas widać pasek „Przykład – to nie są Twoje koszty · Zakończ”. „Dodaj” kończy przykład i otwiera własną księgę, więc prawdziwy koszt nie zginie.

## „Jak rósł dom” (`costs/Chronicle.kt`, `ui/ChroniclePanel.kt`)

- Słupki miesięcy są suwakiem: palec po nich buduje dom i cofa budowę. Po otwarciu historia odtwarza się raz sama. Podpis mówi „według dat kosztów”.

## Sprawdzenie

- Testy Androida: 1268, bez błędów; lint bez błędów. Nowe testy obejmują oba stropy na ośmiu domach, przykład, kronikę, pierścień i bryły (`Version1425Test`).
- Obejrzane w aplikacji na emulatorze: strop pod dachem w kronice (także w domu z dodaną jaskółką), przykład, pierścień, bryły parteru.
- Nieocenione tutaj: płynność i dźwięk na telefonie.
