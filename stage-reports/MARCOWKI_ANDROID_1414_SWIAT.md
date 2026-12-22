# BuildApp 1414 · Świat pod wyspą i wokół niej

Gałąź `worktree-agent-a34dd09cab92660db`, od `a5e2b731` (1413), ze scaloną działką z cięciami i `main` (statystyki, furtka, kamera nad dachem, audyt). Bez push. APK dla OWNER-a wydaje koordynator.

Świat obejrzano w aplikacji na emulatorze (Android 10, GLES, bez akceleracji): Marcówki w dzień, na prostokącie i na działce z cięciami, z czterech stron. Resztę oceniano w podglądzie na komputerze: ten sam Filament 1.75.1, te same siatki, materiały i światło, uproszczony dom. **Telefonu nie było**, więc płynności nikt nie zmierzył.

Emulator wykrył błąd, którego nie pokazały ani testy, ani podgląd: aplikacja kończyła się przy pierwszym wejściu w tryb Kinowy, bo Filament na Androidzie źle liczy rozmiar mniejszych kopii obrazu. Poprawione i objęte testem; po poprawce aplikacja uruchomiła się dwa razy bez błędu.

## Co się zmieniło

- **Spód wyspy.** Skała jest bryłą, nie powierzchnią obróconą wokół osi. Ma główny kil poza środkiem, osiem mniejszych o różnej głębokości, pionowe filary i szczeliny, półki na nierównych wysokościach, nawisy, zwisające zęby i luźne odłamki przy dole. Trójkąty mają jeden rozmiar niezależnie od nachylenia, więc nic się nie rozciąga.
- **Rysunek skały.** Jeden namalowany w kodzie obraz spękanego wapienia, nakładany z trzech stron w dwóch skalach. Jasne krawędzie, ciemne chłodne zagłębienia, mech tam, gdzie się utrzyma.
- **Zieleń.** Krzewy i pnącza z wyciętych liści, na brzegu i półkach. Zielone kolce zniknęły. Ziemia pod trawnikiem jest ciemnobrązowa zamiast pomarańczowej i częściowo zasłonięta kamiennym brzegiem.
- **Chmury.** Bryła ze spiętrzonych kul: kłęby wystają nad własną podstawę, doliny są niebieskie. Drobne kłębki są w obrazie przyklejonym do świata. Chmury już się nie obracają; przesuwa się tylko ten drobny rysunek.
- **Horyzont.** Pokład sięga 120 rozpiętości wyspy zamiast 25, a krawędź ginie w mgle. Stoi na nim 6 bliskich grup skał, 15 dalszych, 11 pasm gór i 2 dalekie latające wyspy. To geometria z paralaksą, w skyboksie nic nie jest namalowane.
- **Mgiełka.** Skała i zieleń przechodzą w światło chmury tuż nad jej lokalną wysokością. Nie ma twardej linii przecięcia ani dodatkowych przezroczystych warstw.
- **Wodospady.** Do siedmiu, o różnej szerokości, z jaskiń pod brzegiem. Dwie warstwy nitek przyspieszających ze spadkiem, piana przy progu, rozpad na krople i opar w chmurze. Ruch pochodzi z jednego parametru zegara domu, więc zatrzymuje się razem z nim.

## Działka z cięciami

Skała powstaje z odległości od obrysu (`Plot.rim`), a nie z kątów od środka. Wcięcie jest otwarte na całą głębokość, a wysunięty odcinek dostaje własną skałę pod spodem. Źródła szukają prostego kawałka brzegu z wolną przestrzenią przed sobą; gdy go nie ma, wodospadu w tym miejscu nie będzie.

Testy sprawdzają to na losowych działkach czterech domów: szczelność siatki, skałę przy całym brzegu i narożnikach, skałę pod każdą częścią trawnika, brak skały daleko poza obrysem, długość krawędzi trójkątów i tor wody.

## Liczby

| | 1413 | 1414 |
| --- | --- | --- |
| Spód wyspy (skała + zieleń) | 9 tys. trójkątów | 63 + 13 tys. |
| Pokład chmur | 78 tys., zawsze cały | 89 tys. w 14 wycinkach |
| Skały w chmurach | 39 tys., zawsze całe | 56 tys. skały + 21 tys. zieleni, w częściach |
| Woda | 0,5 tys. | 4,5 tys. |
| Razem | ok. 126 tys. | ok. 247 tys. |
| Materiały chmur i skał | 94 i 96 KB | 28 i 29 KB |

- Trójkątów jest dwa razy więcej, ale kamera pomija części poza kadrem. Wywołań rysowania jest najwyżej ok. 55, w kadrze mniej; dokładnej liczby w kadrze nie zmierzono.
- Skała, chmury i zieleń nie liczą cieni, odbić ani szumu na piksel. Słońce i niebo dostają jako kilka parametrów, które idą za porą dnia, pogodą i zegarem.
- Generowanie na JVM hosta (4 rdzenie), pierwszy raz: chmury 0,4–0,7 s, skały w chmurach 0,4–0,9 s, wyspa 0,5–1,0 s, obrazy ok. 0,5 s. Kolejna wyspa po rozgrzaniu: 0,13 s. Wszystko w tle. Na telefonie nie mierzono.
- Po zmianie działki stara skała stoi, aż nowa będzie gotowa.

## Sprawdzenie

- Po scaleniu z `main`: 853 testy, 0 błędów, 3 pominięte. Lint: 0 błędów, 44 ostrzeżenia, tyle samo co w 1412. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Emulator: domyślny widok, oddalony, nisko, spod wyspy, z góry, działka z cięciami z dwóch stron. Okno dwa razy zamarło na ekranie wczytywania (`reserveNext failed`, tak samo robi 1412); pomogło wyjście i powrót.
- Po tych zrzutach zmieniono już tylko położenie krzewów na dalekich wyspach.
- W wyglądach bez własnego nieba skała dostaje to samo wypełnienie światłem co dom (w „Zmierzchu” cień byłby inaczej czarny); jest na to test, obrazu nie oglądano.
- Podgląd na komputerze: prostokąt, koło i działka z cięciami; dzień, zmierzch, noc, śnieg. Zestawienie z referencjami: `final.png` w katalogu `w1414` scratchpadu, poza repozytorium.

## Czego brakuje do referencji

- Chmury są miękkie i gęste, ale to nadal powierzchnia: bez prześwitujących, postrzępionych brzegów. W oddali większe kłęby wyglądają trochę jak zaśnieżone wzgórza.
- Skała od strony słońca bywa zbyt obła, z zaokrąglonymi dziurami. Referencja ma większe, ostrzejsze płaszczyzny.
- Zieleń jest uboższa niż na głównej referencji: brzeg to krzewy, nie las. Drzewa w ogrodzie są nadal proste i odstają od nowych liści.
- Dalekie góry są łagodne; brak im ostrych grani.
- Niebo zostało bez smug i świetlistych akcentów z referencji.
- Ruchu wody nie oceniono w płynnym obrazie. Na emulatorze widać tylko, że kolejne klatki mają inne nitki.

## Na telefonie sprawdzić

1. Czas wczytywania domu: skała liczy się równolegle z nim.
2. Płynność przy pełnym oddaleniu, z „Żywym domem” i bez.
3. Ruch wodospadów: tempo, szew pętli co 96 s, kołysanie.
4. Zmianę działki: czy skała podmienia się bez dziury.
5. Pozostałe wyglądy z ogrodem: skała ma tam teraz ten sam nowy materiał, bez wody i mgiełki. W podglądzie ich nie oglądano.
6. Czy liście i dalekie chmury nie migoczą przy obrocie.

## Pliki poza przydziałem

`Scenery.kt` (pusta siatka klifu, kolor ziemi), `SceneryEntities.kt` (pominięcie klifu), `technical.mat` (usunięta gałąź klifu; przebudowane `technical`, `pieces` i `garden`), `PreviewViewModel.kt` (jedna linia: skała liczy się od początku wczytywania domu). Po scaleniu z innymi zmianami `.mat` trzeba ponownie uruchomić `tools/compile-materials.sh`.
