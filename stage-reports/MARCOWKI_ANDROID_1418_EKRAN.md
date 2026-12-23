# 1418 · Ekran edycji domu

Polecenie OWNERA z 2026-12-22: dom edytuje się tak jak ogrodzenie. Dotykasz rzeczy, pojawiają się na niej uchwyty, ciągniesz i dom się zmienia.

## Co jest

- **Wejście i wyjście.** „Edytuj dom” w menu ⋮ albo „Edytuj” na panelu przytrzymanego elementu. Dolna półka przechodzi w jedno szkło edycji. Kamera zostaje wolna. „Wstecz” cofa o jeden krok, „Gotowe” kończy. W ⋮ zostają wtedy warstwy domu i „Przywróć dom z analizy” z pytaniem.
- **Wskazywanie.** Dotknięcie obrysowuje element i stawia na nim uchwyty. Drugie dotknięcie w to samo miejsce przechodzi do tego, co go trzyma albo stoi za nim (okno, ściana, piętro). Mały element łapie palec z 22 dp. Piętra wybiera się z panelu.
- **Uchwyty.** Bok, góra, narożnik, całość. Stoją na domu w każdej klatce i nie zachodzą na siebie; zasłonięte są blade. Granica ustępuje trochę i trzyma, wyrównanie łapie z drgnięciem i cienką linią, liczba jedzie obok palca. Odmowa odsyła uchwyt i mówi obok niego dlaczego. Pociągnięcie zaczęte, gdy dom się jeszcze przelicza, nie ginie.
- **Dokładne ustawianie** (dopisane 2026-12-23). Każdy uchwyt pokazuje swoją liczbę, a odległości do ścian leżą na domu jak miarki. Dotknięcie liczby otwiera klawiaturę, przeciągnięcie liczby ciągnie uchwyt. Ostatnia liczba czeka trzy sekundy tam, gdzie palec puścił. Uchwyt łapie linie, lica i środki: rysuje linię, blado obrysowuje to, z czym się zrównał, i mówi słowem („w linii ze ścianą”, „na środku”). Wolny palec w pobliżu dostaje drobny ruch. Magnes „Przyciąganie” w szkle edycji wyłącza to i jest pamiętany.
- **Panel.** Zakładki Wymiary, Położenie, Kształt, Rodzaj, Wygląd. Wiersze z − i +, wpisywanie na klawiaturze aplikacji w metrach albo centymetrach, wybory jako obrazki. Panel rysuje każdą kartę, którą przyśle silnik, także z nieznanymi nazwami.
- **Kolor i materiał.** Najpierw kolory tego domu, potem krótka paleta (elewacja, dach i ramy, drewno), na początku rzędu „Inny kolor”. Materiał widać jako próbkę.
- **Dodawanie.** Obrazki z nazwami, potem dotknięcie miejsca. Ściana ma początek i koniec.
- **Usuwanie** bez pytania, z „Cofnij”. Pytanie pada tylko wtedy, gdy zniknęłoby coś jeszcze, i mówi co.
- **TalkBack.** Uchwyty są regulowane, a wszystko da się zrobić z panelu, bez przeciągania.

## Gdzie

`apps/android/.../ui/edit/` (sesja, matematyka uchwytów, wskazywanie, liczby, słowa, obrazki, panel), słowa w `res/values/edit_house.xml`, opis w `apps/android/DESIGN.md`. Ekran nie zna żadnej zasady o ścianach ani dachach: wszystko bierze od silnika.

## Sprawdzone

Testy bez urządzenia: sesja ze skryptowanym silnikiem, rzut i osie na prawdziwym domu z wielu stron, rozstawianie uchwytów, wskazywanie, liczby, słownik porównany z `packages/editing/src/vocabulary.json`.

## Niesprawdzone

**Żadnego stanu edycji nikt jeszcze nie widział narysowanego przez aplikację**, ani na telefonie, ani na emulatorze. Maven Central odmawiał pobrania biblioteki do rysowania Compose na komputerze (429, próby od 22:57 do 00:29 i jeszcze raz o 04:33), więc nie ma obrazów dnia i nocy, pisma 1,3, szerokości 360 dp ani poziomu. Zamiast tego: obrazki opcji i dodatków obejrzane po narysowaniu z tych samych ścieżek, szerokości słów policzone z krojów pisma aplikacji (360 i 411 dp, pismo 1,0 i 1,3), a układ sześciu stanów panelu obejrzany na makiecie HTML z tymi samymi wymiarami. To nie zastępuje spojrzenia na ekran.

Do obejrzenia na urządzeniu: przejście półki w szkło edycji, uchwyty na jasnej i ciemnej ścianie, płynność ciągnięcia, liczba obok palca, klawiatura, liczby na uchwytach i miarki, noc, duże pismo, telefon w poziomie, TalkBack.

Elementy z podglądu, które linie zastępują (`hidden`), nie są chowane: stara ściana stoi pod liniami nowej aż do puszczenia palca.
