# BuildApp 1435 · Ściana jako jedna płaszczyzna, ruch w każdą stronę, gwarancje, pamięć domu

OWNER: ściana dzieli się na słup i górę zamiast być jednością; widać linie przecięć; balkonu nie da się wysunąć; część ściany ma się dać wydzielić po przytrzymaniu; gwarancje mają wyglądać jak „Dodaj koszt” i pojawiać się po przytrzymaniu komina, pieca i innych, z plikami; siła rzeźbienia za słaba; placki trawy i trawa nieodświeżana po przesunięciu; dom ma być zapamiętany między uruchomieniami.

## Przyczyna wspólna
Ściana domu jest w modelu zbiorem odcinków: nad garażem, nad otworem, na każdej kondygnacji osobno. Trzy skutki:
- Kolor zapisywał się na odcinku, więc „cała elewacja” kończyła się na jego brzegu.
- Każdy odcinek jest pełną bryłą, więc na styku dwóch odcinków stoją schowane ściany końcowe, a pod wyższą kondygnacją schowane góry murów. Leżą dokładnie na krawędzi lica i wychodziły na nią pojedynczymi pikselami: to są przerywane linie.
- Przesunięcie elementu trzeba było uzgodnić z każdym sąsiadem osobno, więc silnik wolał odmówić.

## Ściana jako jedna powierzchnia
- Wykończenie należy do strony ściany, nie do odcinka. Malowanie „Całej elewacji” obejmuje całą płaszczyznę: słupy przy garażu, pasy nad nimi, obie kondygnacje, końce ścian poprzecznych.
- „Wydziel część” po przytrzymaniu ściany: prostokąt, trójkąt albo inny kształt w miejscu przytrzymania. Część ma własny kolor i materiał, przesuwa się ją i rozciąga jak okno. Część wypukła względem drugiej leży na niej warstwą.
- Zapisane wcześniej zmiany domu otwierają się tak samo.
- Ukryte ściany końcowe: ściana zakryta przez sąsiada tylko częściowo jest cięta dokładnie wzdłuż granicy zakrycia, a zakryty kawałek ustępuje na ekranie widocznemu licu (`scene/Buried.kt`, `technical.mat`). Powierzchnia się nie zmienia, kawałek zostaje i pokazuje się po zdjęciu kondygnacji. Tak samo traktowane jest lico schowane wewnątrz innej bryły: ściana pod warstwą farby albo okładziny, koniec balkonu wpuszczony w pas obok. Sprawdzone na osobnym wzorcu: ten sam dom narysowany z wygładzaniem krawędzi porównany z obrazem 4× większym, z pięciu stron. Styki ścian są czyste; zostają pojedyncze punkty na krawędziach ram okien, balustrady i progu.
- Bok warstwy farby: farba jest cienką płytą i jej pięciomilimetrowy bok łapał słońce pod innym kątem niż ściana, więc na styku dwóch jednakowych powierzchni zostawała jasna przerywana kreska. Bok jest teraz oświetlony tak jak lico (`scene/Coat.kt`). Okładziny grubsze niż 12 mm mają własne boki jak dotąd.
- Faktura na pasie i czole balkonu: malowanie „Całej elewacji” kolorowało pas nad garażem i czoło balkonu poprawnie, ale cegła, kamień i deski rysowały się tylko na odcinkach ścian. Narożnik bocznej ściany zostawał przez to gładki. Pas i czoło mają teraz tę samą fakturę co ściana, z którą leżą równo (`PresentationMode.kt`).
- Ściana widziana prawie z kantu: głębokość ukrytego kawałka liczy się wtedy z błędem kilkunastu centymetrów i stałe odsunięcie nie wystarczało. Odsunięcie rośnie, gdy kawałek ustawia się kantem do kamery. Boki stropodachu, wcześniej pomijane, są traktowane tak samo.
- Paski pod okapem: strop lany kończył się równo z licem ściany i walczył z nim o te same piksele. Kończy się teraz 2 cm za licem.
- Zszycie: każdy narożnik, który leży na krawędzi sąsiada, staje się narożnikiem obu. Sprawdzone na 136 scenach: żaden element nie doszedł ani nie ubył, największe przesunięcie to 0,06 mm, a na ścianach i ich wykończeniach nie zostaje ani jedna pionowa krawędź bez wspólnych narożników. W domu poglądowym trójkątów jest o 11% więcej, a samo zszycie trwa na komputerze około 0,05 s.

## Ruch
- Balkon: wysuwanie w głąb i na boki jednym uchwytem, przedni bok i narożniki osobno, wysokość.
- Ściana, okno, drzwi, brama, pokój, komin, okno dachowe, schody, taras, słup, belka: uchwyt przesuwa w każdą stronę, w którą jest miejsce. Okna do podłogi i drzwi mają teraz także pion.
- Zakres uchwytu jest sprawdzany co krok, więc element dojeżdża do przeszkody i staje, zamiast odmówić w połowie drogi.
- Deska okapowa dzieli się razem z okapem. Wcześniej silnik odmawiał wysunięcia części ściany pod okapem.
- Lista zmian dla projektanta pokazuje też ścianę przesuniętą wzdłuż niej samej. Ścianka na poddaszu podczas przeciągania kończy się pod sufitem, tak jak po puszczeniu.
- Co się nie rusza samo: stropy idą za ścianami, kondygnacja nie ma uchwytu, rama szczytu i dach mają swoje wymiary i krawędzie, a balkon między dwiema ścianami trzyma się obu.

## Gwarancje i przeglądy
- Karta w wyglądzie „Dodaj koszt”: te same pola, przyciski i klawiatura.
- Po przytrzymaniu komina, pieca, dachu, okna, bramy i innych elementów panel pokazuje gwarancję i najbliższy przegląd tego elementu.
- Do wpisu dokłada się zdjęcia i pliki PDF: fakturę, paragon, protokół.
- Wpisy sprzed tej wersji otwierają się bez zmian.

## Działka
- Rzeźbienie: skala siły zmieniona, 100% działa mocniej.
- Trawa: źdźbło bardzo blisko kamery albo tuż przy jej płaszczyźnie nie rozciąga się już w wielki trójkąt.
- Po przesunięciu ściany, podjazdu, ścieżki i ogrodzenia trawa i ziemia pod nimi są liczone od nowa.

## Wczytywanie
- Przeliczony dom (krawędzie, dachówki, cegły, stropy, plac, teren, trawnik) zapisuje się na telefonie i przy następnym uruchomieniu jest odczytywany. Zapis powstaje 12 s po ostatniej zmianie; jeśli aplikacja zostanie zamknięta wcześniej, następne otwarcie policzy dom od nowa.
- Uszkodzony zapis, inny dom, inna działka albo inna wersja aplikacji są pomijane i dom liczy się jak dotąd.
- Pomiar na komputerze: 1,86 s bez zapisu, 0,75 s z zapisem. Plik domu ma 16,5 MB. Telefon nie był mierzony.

## Sprawdzenie
- Android: 1379 testów w 164 klasach, 0 nieudanych, 3 pominięte. Jeden test dostosowany do nowej zasady: bok warstwy farby jest oświetlony jak lico, do którego należy.
- Lint: 0 błędów, 82 ostrzeżenia, tyle co wcześniej.
- Silnik, geometria, model, sceny i rzut (TypeScript): zielone, kontrola typów bez błędów. Testy architektury: 339 zielonych i te same 19 nieudanych co przed zmianą.
- Emulator: obejrzany dom po starcie, cała elewacja w kamieniu, cały bok garażu w cegle od krawędzi do krawędzi, wydzielona część z uchwytami, balkon wysunięty o 0,8 m. Po ostatniej poprawce styków obejrzane ponownie: start, front i bok garażu.
- Styki ścian na zrzucie z emulatora: bez linii także po czterokrotnym podbiciu kontrastu.
- Nie sprawdzone: wygląd styków i czas startu na telefonie. Przy kamerze ustawionej prawie równolegle do ściany mogą zostać pojedyncze punkty na styku.
