# BuildApp 1417 · Wygląd domu w dolnym panelu

**Na emulatorze ani telefonie nikt tego jeszcze nie widział.** Sam panel narysowano na komputerze (Compose na JVM, tło zastępcze) i tam przeciągnięto go sztucznym palcem. Kamera, prawdziwe rozmycie szkła i płynność czekają na telefon.

## Jeden panel, trzy położenia

| Położenie | Co widać | Pociągnięcie w górę | Pociągnięcie w dół, „wstecz” |
| --- | --- | --- | --- |
| Koszt | „Wydano”, „Dodaj koszt”, stan budowy | wygląd | sam uchwyt (jak dotąd) / wyjście jak dotąd |
| Wygląd | to samo i pod spodem rząd ośmiu wyglądów | etapy | koszt |
| Etapy | to samo i dotychczasowy panel etapów | – | wygląd |

- Jest jedna tafla szkła. Etapy miały dotąd trzy własne szybki pod kwotą; teraz leżą na wspólnej, a ich przyciski mają zwykłe tło.
- Panel idzie za palcem piksel w piksel tam, gdzie rośnie. Wygląd i etapy są prawie tej samej wysokości, więc między nimi palec ma do przejścia 96 dp i prowadzi samą przemianę: obrazki zbiegają się do wybranego, a z tego miejsca rozwija się oś etapów.
- Jedno pociągnięcie to jedno położenie. Najmocniejszy rzut nie przeskoczy wyglądu. Zawrócenie palca cofa ruch, złapanie w biegu też działa. Ciągnąć można za uchwyt i za całą taflę, także zaczynając na obrazku.
- **Dotknięcie uchwytu:** koszt → wygląd → etapy → koszt. Z etapów wraca od razu do kosztu; jeden krok w dół daje pociągnięcie albo „wstecz”. X w etapach też zamyka do kosztu, przejściem bez pokazywania wyglądów po drodze.
- Lista etapów rośnie teraz w tej samej tafli; wcześniej podmieniała panel w jednej klatce.
- TalkBack czyta uchwyt jako „Rozwiń wygląd domu”, „Rozwiń etapy budowy” albo „Zwiń etapy budowy”, a drugi kierunek ma jako akcję.
- Dom przesuwa się raz, po puszczeniu palca, i stoi w miejscu między wyglądem a etapami. Dotknięcie domu nie zamyka wyglądów, bo służą do porównywania; etapy zamyka jak dotąd.

## Osiem wyglądów

Model, Realistyczny, Kinowy, Makieta, Kreska, Techniczny, Prześwietlenie, Światłokopia. Każdy ma obrazek tego samego domku narysowanego w swoim stylu; stara strona miała tylko listę nazw. Wybrany ma obwódkę, znaczek i grubszą nazwę, a rząd sam ustawia go na środku. Zmiana działa od razu, z dotychczasowym miękkim przejściem.

## Co zniknęło

- „Wygląd modelu” w panelu logo, jego strona i kategorie.
- Z wyboru: Przytulny, Wieczór, Szczegółowy, Baśniowy, W słońcu. Kod rysowania tych wyglądów został w rendererze.
- Warianty „Materiały / Neutralny / Grupy elementów” wyglądu Model. Model rysuje się zawsze w „Materiały”.
- „Efekty HDR” przeniesione do menu ⋮ jako „Efekty światła: pełne / lżejsze”, widoczne w Kinowym. Bez tego telefon z zapisanymi lżejszymi efektami nie miałby drogi powrotu.

| Zapisany wygląd | Otworzy się |
| --- | --- |
| Szczegółowy | Realistyczny |
| W słońcu | Kreska |
| Przytulny, Wieczór, Baśniowy, nieznany | Kinowy |
| brak zapisu (pierwsze uruchomienie) | Realistyczny, jak dotąd |

Zapis na telefonie jest przy tym poprawiany.

## Sprawdzone

- Testy JVM: 1005, 0 błędów, 4 pominięte (włączane osobną zmienną). Nowe obejmują położenia, rzuty, zawracanie, „wstecz”, ruch 1:1, osiem wyglądów i przeniesienie każdego zapisanego. Lint: 0 błędów, 44 ostrzeżenia, żadne w nowych plikach. Testy urządzeniowe się kompilują, nie były uruchamiane.
- Na obrazkach: trzy położenia w dzień i w nocy, oba przejścia po kilka kroków, czcionka 1,3, szerokość 360 dp, poziom, dom bez kosztów, lista etapów.
- Podczas przeciągania ekran wokół panelu nie był ani razu składany od nowa (licznik w próbie).

## Niesprawdzone i braki

- Płynność na 120 Hz: nie zmierzono. Szkło zmienia rozmiar w każdej klatce ruchu, tak jak przy statystykach.
- Dotknięcie kwoty przy otwartym wyglądzie: rząd wyglądów znika w jednej klatce, gdy tafla rusza w statystyki.
- Panel jest wyższy o rząd wyglądów, więc w poziomie na niskim ekranie zajmuje większą część kolumny.
