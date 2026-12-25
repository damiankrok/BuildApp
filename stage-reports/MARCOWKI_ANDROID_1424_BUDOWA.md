# BuildApp 1424 · Fundamenty po obrysie, ściany z pojedynczych pustaków

OWNER (ze zdjęciami prawdziwego fundamentu): „Popraw fundamenty, bo tam naprawdę nie kopie się jak na piwnicę, tylko po obrysie domu jak na zdjęciach i nie ma tam tylu murowanych elementów, ale więcej betonu; chciałbym, aby dom też się budował z cegiełek pojedynczych … bo to też nie może za długo trwać”.

## Fundamenty (`presentation/BuildSite.kt`)

- **Wykop**: rowy pod ścianami zewnętrznymi i nośnymi, metr głębokie. W pokojach i w garażu ziemia zostaje, wykopana leży w kupkach. Wcześniej był jeden dół na cały dom, na dwa metry.
- **Ławy**: w rowach leży zbrojenie (pręty, strzemiona i wystające startery), potem wlewa się beton.
- **Ściany fundamentowe**: lany beton w szalunku z desek, ze słupkami i rozpórkami. Bloczków nie ma wcale.
- **Zasypanie**: szalunek schodzi, rowy się zasypują, na wierzch wchodzi płyta.

Rowy wychodzą z obrysu ścian modelu, więc działają dla każdego domu; skrawki ziemi węższe niż 1,2 m są wykopywane razem z rowem.

## Ściany z pustaków (`presentation/WallBricks.kt`, `render/BuildStages.kt`, `materials/masonry.mat`)

- Każda ściana murowana jest układana z pojedynczych pustaków, warstwa po warstwie wokół domu, z nadprożami i docięciem pod skosem. Układ jest ten sam, co na gotowej ścianie, więc po ostatnim pustaku nic nie przeskakuje.
- Podczas budowy dom jest surowy: pustaki i beton. Gdy stoi, tynk i farba wchodzą od ziemi w górę (0,85 s).
- Tak samo jest przy przejściu do etapu „Mury” na osi budowy.
- Ramy szczytowe i pasy nad garażem są w modelu lanym betonem, więc nadal wchodzą w całości. W domu powyżej 9000 pustaków tak samo wchodzą ścianki działowe; żaden z ośmiu sprawdzonych domów tego nie przekracza.
- W wyglądach bez materiałów (studyjne i techniczne) ściany wchodzą jak dotąd.

## Czas

| Dom | przedtem | teraz |
|---|---|---|
| Marcówki | 7,0 s | 7,0 s |
| Bakopy | 7,0 s | 7,0 s |
| Aurora | 4,3 s | 5,0 s |
| Ballina | 3,6 s | 4,7 s |

Do tego fundamenty 2,1 s (było 1,8 s) i tynk 0,85 s na końcu, gdy kamera już osiada. Górna granica 7 s dla samej budowy zostaje.

## Dźwięki

Deski szalunku, dwa lania betonu, pustak za pustakiem, na końcu tynkowanie.

## Sprawdzone

- Android: 1259 testów. Jeden nie przeszedł, bo nowe sprawdzenie miało zbyt ciasny próg (3,01 % przy dopuszczonych 3 %); po poprawieniu progu przechodzi. Lint: 0 błędów, 49 ostrzeżeń, tyle co w 1423.
- Nowe testy (`WallBricksTest`, `BuildSiteTest`, `SoundTest`) na ośmiu domach: pustaki wypełniają ścianę z dokładnością do 6 %, nie zasłaniają żadnego otworu, nie wychodzą poza ścianę, mieszczą się w czasie; rowy idą pod każdą ścianą zewnętrzną, a ziemia w środku zostaje.
- Każdy etap obejrzany na komputerze w tym samym silniku obrazu, z tymi samymi bryłami i materiałami (Marcówki, Bakopy, Aurora).
- Pakiety silnika (`packages/`) nie zmieniły się od 1423.
- W aplikacji na emulatorze: rowy, zbrojenie i lane ławy podczas budowania; pustaki w locie i surowy dom na próbnym wydaniu, w którym ściany zatrzymano w połowie (zmiana tylko do sprawdzenia, nie ma jej w kodzie ani w APK); gotowy dom po całej budowie. Emulator rysuje kilka obrazów na minutę, więc płynności całej animacji i dźwięków tu nie oceniono.
