# BuildApp 1429 · Edycja z góry na prawdziwym domu

OWNER: bez osobnego widoku; kamera ma stać nad domem, a ściany mają się przesuwać fizycznie pod palcem. Ściany łazienki nie dało się przesunąć w poprzek, tylko wzdłuż. Zlecony audyt i narada.

## Audyt edycji 1428
| Co | Ustalenie |
| --- | --- |
| Ściana ze zrzutu nie idzie w poprzek | Wymiar „2,98 m” leżał na środkowym uchwycie i był sprawdzany przed nim. Pociągnięcie za środek przesuwało rysunek, działały tylko końce, czyli długość. |
| Czy silnik na to pozwala | Tak: ta ściana może pójść od −0,10 do +1,75 m. Wina leżała w ekranie, nie w silniku. |
| Końce ściany | Ciągnięte przypadkiem skracały ścianę i odrywały ją od sąsiedniej. Nic o tym nie mówiło. |
| Odmowa | Puszczenie ściany w miejscu, gdzie nie może stać, cofało ją na początek. |
| Tempo | Przy prowadnicach ściana szła wolniej niż palec (około 35%). |
| Rzut | Płaski rysunek zamiast domu, panel zajmował do 42% ekranu. |

## Narada: osiem zasad
1. Uchwytem jest cała ściana. 2. Liczba nie połyka ruchu. 3. Jeden widok: prawdziwy dom od góry. 4. Ściana trzyma się palca jeden do jednego. 5. Odmowa zatrzymuje, a nie cofa. 6. Metry kwadratowe na podłodze zmieniają się na żywo. 7. Końce tylko na życzenie. 8. Niski panel.

Odrzucone: osobny rzut, przytrzymanie przed ruchem, kamera pod kątem 45–60°, ściany ucięte w połowie, strzałki gizmo w widoku z góry, samoczynne przybliżanie.

## Co jest teraz
- „Edytuj” zdejmuje dach i wyższe piętra, a kamera staje nad domem (`PreviewViewModel.lookDown`, `OrbitCamera.overStorey`). „Cały dom” wraca do widoku 3D z uchwytami dachu, jaskółek i wysokości. Piętra wybiera się u góry; obraz przy tym nie skacze.
- Ścianę łapie się w dowolnym miejscu i ciągnie w poprzek, bez wcześniejszego wybierania. Okno i drzwi jadą wzdłuż ściany. Ruch po podłodze przesuwa widok, dwa palce przybliżają (`ui/edit/EditAbove.kt`).
- Pod palcem rusza się bryła domu, nie rysunek. Silnik podaje przesunięcia i nowe bryły sąsiednich ścian i podłóg (`PREVIEW` z `solid`, `LiveHouse`, `LiveSolids`).
- Pokoje, które się zmieniają, pokazują metraż i różnicę, np. „6,1 m² (+0,9)”. Reszta jest przygaszona.
- Gdy ściana nie może iść dalej, zostaje w ostatnim dobrym miejscu, robi się czerwona i pada krótki powód. Palec może przejść dalej, za przeszkodę. Po puszczeniu ściana zostaje tam, gdzie stała.
- „Zmień długość” pokazuje uchwyty na końcach. Ściana, która nie dochodzi do następnej, ma czerwoną przerwę z wymiarem.
- Panel: nazwa, strzałki po jednym kroku i „Więcej” z resztą ustawień.

## Czego nie ma
- Trzy domy mają w modelu jedną kondygnację i nie mają pokoi: ściany się przesuwa, ale bez metraży.
- W domu w Bakopach pięciu odcinków ścian zewnętrznych nadal nie da się przesunąć w bok.
- Tarasy z desek zmieniają się dopiero po puszczeniu palca.
- Przerwę między ścianami aplikacja pokazuje, ale sama jej nie zamyka.

## Sprawdzenie
- Testy Androida: 1296, 0 błędów, 4 pominięte. Lint: 0 błędów, 51 ostrzeżeń. Testy silnika edycji: 135 przeszło, 9 pominiętych (domy bez pokoi).
- Silnik na sześciu domach: to, co widać podczas ciągnięcia, zgadza się z domem po zmianie (do 5 mm).
- Ekran bez telefonu, na wymiarach S25 Ultra: każde piętro sześciu domów mieści się między paskiem a panelem, a dotknięcie wraca w to samo miejsce domu.
- Przeciąganie na sztucznym silniku: ściana za środek w poprzek, zatrzymanie na przeszkodzie i przejście za nią.
- Plik APK: numer 1429, podpis i wyrównanie zgodne z poprzednimi wydaniami.
- Ekranu nie uruchomiono: ta maszyna nie ma emulatora. Płynności, wyglądu i czucia pod palcem na telefonie nie sprawdzono.
