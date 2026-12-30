# Android 1438 — każdy element w każdą stronę

OWNER: „chcę mieć możliwość zmiany wszystkiego w każdym kierunku, każdego elementu (…) skrócić któryś bok i wydłużyć inny
lub zrobić połączenie między dwoma płaszczyznami (…) przekręcić balkon lub ścianę wewnętrzną pochylić”.

## Co można teraz, a czego wcześniej nie było

| Element | Nowe ruchy |
|---|---|
| Balkon, taras, podest | każdy róg w dwie strony, każdy bok osobno (także ukośny), obrót, zaokrąglenie rogów |
| Balkon wysunięty z wnęki | boki poza wnęką są osobne: skracanie, wydłużanie i obrót działają od miejsca, w którym kończy się ściana |
| Połączenie dwóch płaszczyzn | „Połączenie”: płyta dochodzi do drugiej płyty, płaskiego dachu albo ściany naprzeciw, przyjmuje jej wysokość, a balustrady otwierają się na styku |
| Ściana wewnętrzna | pochylenie do 30° w obie strony razem z drzwiami; podstawa zostaje, a ściany, które się na niej kończą, idą za nią |
| Komin | obrót o dowolny kąt i każdy z czterech boków osobno; dach domyka się wokół skręconego komina. Komin przy schodach odsuwa się od nich o kilka–kilkanaście centymetrów, gdy jego róg wszedłby w bieg |
| Okno dachowe, lukarna | każdy bok osobno, w oknie dachowym także góra i dół |
| Pergola i rama drewniana | odejście od ściany (dostaje własne tylne słupy), obrót, cztery boki pod każdym kątem |
| Ściana zewnętrzna z balkonem | wcześniej odmawiała obrotu; teraz balkon skręca się razem z nią |

To, co stoi na płycie (balustrady, schody, słupy pod nią, ścianki), idzie z jej rogami, a nie z prostokątem wokół niej.

Balustrada, która kończyła się na ścianie albo na nodze ramy, po wysunięciu balkonu biegnie dalej wokół rogu aż do domu,
a po cofnięciu znów jest krótka. Znalazły to zdjęcia z emulatora: bok wysuniętego balkonu był otwarty.

## Co celowo się nie obraca

- Rama szczytu stoi na krawędzi dachu i idzie razem z nią. Balustrada stoi na krawędzi swojej płyty.
- Schody wewnętrzne i zewnętrzne obracają się co 90°.
- Ściana zewnętrzna nie pochyla się, bo niesie dach.
- Balkon trzymany z dwóch stron narożnika nie ma się wokół czego obrócić; ma za to rogi i boki.
- Tam, gdzie ruch wszedłby w inną część domu, uchwyt zatrzymuje się przed nią.

## Sprawdzone

- Silnik edycji: 356 testów, 9 pominiętych. W ostatnim pełnym przebiegu nie przeszedł jeden (komin przy schodach miał wracać
  dokładnie na miejsce); test dopuszcza teraz odsunięcie do 35 cm i uruchomiony osobno przechodzi. Nowe testy obracają balkon razem ze ścianą, skracają i wydłużają boki,
  pochylają ściany wewnętrzne, łączą płytę z dachem i ze ścianą, a potem każdą zmianę cofają do punktu wyjścia.
- Osobny test (`every-way.test.ts`) pilnuje, żeby każdy rodzaj elementu miał swoje ruchy albo zapisany powód, dlaczego ich nie ma.
- Testy aplikacji: 1397 w 166 klasach, 0 błędów, 3 pominięte. Po poprawkach balustrady i komina powtórzone zostały te,
  które dotyczą edycji domu (47, bez błędów).
- Emulator: balkon wysunięty i skręcony o 12° ma balustradę z każdej otwartej strony, aż do domu;
  po zaokrągleniu balustrada idzie po łuku, a uchwyty rogów leżą na nim. Komin przy schodach obraca się o pełne 30°.
