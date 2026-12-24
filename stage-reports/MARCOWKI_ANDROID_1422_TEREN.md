# BuildApp 1422 · Teren działki: wysokości, skarpy, grunt za płotem

OWNER (z telefonu): działka nigdy nie jest idealnie równa; ma się dać zmienić wysokość jej punktów (płasko pod domem, bok opada skarpą), dodać teren poza działką i też go kształtować. Trawa i ziemia na skarpie mają wyglądać inaczej niż na płaskim.

## Edytor

Edycja działki ma dwa tryby: „Kształt płotu” i „Wysokość terenu”. W drugim:

- punkt narożnika albo cały bok ciągnie się w górę i w dół; liczba przy uchwycie to metry względem poziomu domu, a siatka na gruncie pokazuje kształt na bieżąco;
- dotknięcie trawy dodaje własny punkt: górkę albo dołek;
- „Teren za płotem” to pas od 0 do 12 m; od 1 m jego brzeg ma własne uchwyty, a nietknięty idzie za płotem;
- są też „Obniż”, „Podnieś”, „Na poziom domu”, „Wyrównaj wszystko” i cofanie.

Dom, tarasy i pas 1,55 m wokół ścian zostają płaskie. Skarpa nie zejdzie stromiej, niż pozwala odległość od domu; edytor mówi wtedy, dlaczego dalej się nie da. Przesunięty narożnik płotu zabiera swoją wysokość ze sobą.

## Jak to działa

- `presentation/Relief.kt`: to, co powiedział właściciel (miejsca, wysokości, szerokość pasa). Część `Plot`, zapisywana razem z płotem. Działka bez zmian zapisuje się tak jak dawniej.
- `presentation/Terrain.kt`: jedna mapa wysokości dla wszystkiego, co leży albo stoi na działce. Dochodzi do niej ślad nierówności, do 4,5 cm w górę i w dół.
- `presentation/PlanNet.kt`: trawnik i goła ziemia jako równa siatka trójkątów, którą można wygiąć.
- Za gruntem idą: trawnik, brzeg i skała wyspy, ogrodzenie (słupki pionowo), brama i furtka, podjazd, płyty ścieżki, rośliny, zwierzaki, lampy, ptaki na płocie, śnieg i odśnieżanie, plac budowy. Woda nie stoi na skarpie.

## Trawa i ziemia

- Na skarpie nikt nie kosi: trawa jest dłuższa, w kępach, ze słomkowymi końcami i prześwitami ziemi. Źdźbła rosną pionowo, nie prostopadle do zbocza.
- Goła ziemia na skarpie jest sypka i ciemniejsza, z rynienkami po wodzie i wypłukanym piaskiem. Na płaskim jest ubita.

## Czego nie ma

- Mur oporowy, schody terenowe i podjazd z własnym spadkiem niezależnym od terenu.
- Śnieg spadający z dachu liczy lądowanie na poziomie domu, więc nad skarpą tuż przy domu może zniknąć trochę wcześniej.
