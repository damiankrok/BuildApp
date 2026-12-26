# BuildApp 1426 · Bez powiadomień, ściany do stropu, schody na poddasze

OWNER (z trzema zrzutami): powiadomienia mają zniknąć, bo zasłaniają inne panele; czarny panel „Dodaj koszt” ma zniknąć i trzeba znaleźć jego przyczynę; bez przycisku przykładu pod kwotą, przykład dostępny po wejściu w koszt, gdy nic nie dodano; nad betonem nie ma być ścian także przy zdjętym dachu; w jednym z pokoi piętra otwierane schody składane na poddasze.

## Powiadomienia
- „Zapisano… Cofnij” i „Usunięto… Cofnij” nie istnieją. Zmianę widać w kwocie, zapis potwierdza dźwięk. Usunięcie kosztu już wcześniej pytało o zgodę.
- Zostaje jeden komunikat: zapis się nie udał, z „Spróbuj ponownie”. Stoi u góry, nie nad kartą.
- Zdjęcia tak samo: bez „dodano”, „usunięto”, „przewieszono”. Usunięcie zdjęcia najpierw pyta.

## Czarny panel
- Przyczyna: dotknięcie kwoty zawsze otwierało tablicę kosztów. Bez kosztów tablica nie miała czego pokazać, więc zostawał niski ciemny panel z jednym przyciskiem. Przytrzymanie kwoty było wtedy wyłączone.
- Teraz przy pustej księdze kwota otwiera statystyki, a w nich jest „Pokaż na przykładzie”. Usunięcie ostatniego kosztu zamyka tablicę.
- Pod kwotą 0 zł nie ma już żadnego przycisku.

## Ściany kończą się na stropie (`presentation/AtticStory.kt`)
- Ścianki wewnętrzne są ucięte na wysokości stropu na stałe.
- Szczyty i ich ramy pod dachem są całe; przy zdjętym dachu kończą się na stropie. Ta sama siatka, rysowany jest inny jej odcinek (`SceneObject.standing`).
- Liczone przy wczytaniu, także po edycji domu. Zapisany model i silnik edycji się nie zmieniają.

## Schody składane
- Rama w stropie, klapa i trzy odcinki drabiny. Dotknięcie otwiera i zamyka, jak drzwi (2,4 s).
- Miejsce wybiera reguła: pokój pod płaską częścią stropu, z największą liczbą drzwi i wolną podłogą na końcu drabiny. W Marcówkach to korytarz.
- Wymiary i miejsce to założenie wyświetlania. Schodów nie da się jeszcze przesunąć.

## Sprawdzenie
- Testy Androida: 1273, bez błędów; lint bez błędów. Nowe: `AtticStoryTest` (osiem domów).
- Obejrzane w aplikacji na emulatorze: pusta księga → statystyki z przykładem, poddasze i „Bez dachu” ze ścianami do stropu, otwarte schody.
