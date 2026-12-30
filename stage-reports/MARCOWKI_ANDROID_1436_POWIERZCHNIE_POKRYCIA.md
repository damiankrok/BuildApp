# BuildApp 1436 · Jedna powierzchnia pod palcem, prawdziwe pokrycia dachu

OWNER: pas nad garażem zaznacza się razem z dachem garażu zamiast ze ścianą; boczna ściana nie obejmuje go w obrysie; dach po wybraniu materiału zmienia tylko kolor, a powinien zmienić materiał i animację; sprawdzić cały dom pod kątem takich zaznaczeń.

## Przyczyny
- Punkt dotknięcia ginął. Bok domu nie jest obiektem sceny, więc telefon nie umiał powiedzieć silnikowi, gdzie dokładnie jest palec. Silnik odpowiadał wtedy o elemencie (dach, słup, balkon), a nie o płaszczyźnie.
- Pas nad garażem należy w modelu do stropodachu. Gdy miał kolor dachu, wypadał z powierzchni ściany.
- Obrys liczono dla odcinka ściany, a malowano całą powierzchnię, więc linia i farba się różniły.
- Do czasu odpowiedzi silnika ekran pokazywał pudło dotkniętego elementu z jego nazwą.
- Dachówka na telefonie była jedna dla każdego dachu. Wybór „Metal” zmieniał jej kolor.

## Zaznaczanie
- „Materiały”: dotknięcie słupa, pasa, czoła balkonu albo ściany bierze jedną płaszczyznę, nazwaną „Cała ściana”.
- Obrys biegnie wokół sumy wszystkich kawałków, które zostaną pomalowane: trójkąty leżące w jednej płaszczyźnie są łączone, a szczeliny do 6 cm zamykane (`packages/editing/src/outline.ts`).
- Dach ma obrys każdej połaci. Dach płaski ma obrys samego wierzchu, a jego pas należy do ściany także wtedy, gdy oba mają ten sam materiał. Pomalowanie dachu nie zmienia pasa.
- Połać i ściana dostają linię tylko wtedy, gdy są zwrócone do patrzącego.
- Dopóki silnik nie odpowie, nic nie jest zaznaczone.
- Przód lukarny jest zwykłą ścianą, a dach lukarny malowany razem z połacią jest z nią zaznaczany.

## Pokrycia dachu
Pokrycie wynika z materiału dachu w modelu (`RoofCoverSpec.of`). Dach bez wybranego materiału wygląda jak dotąd.

| Materiał | Co leży na dachu |
|---|---|
| Dachówka płaska | proste płytki, rzędy przesunięte o pół |
| Dachówka falista | wysoka fala i rynna |
| Blacha na rąbek | pasy 50 cm od okapu do kalenicy, stojący rąbek |
| Metal | arkusze 1 m z żebrami |
| Papa, membrana | pasy 1 m z zakładem |

- Zmiana materiału układa dach na oczach. Dachówki przychodzą falą, a blacha i papa rozwijają się od okapu do kalenicy.
- Fala po dotknięciu: dachówki podskakują i się obracają, a długie arkusze tylko lekko się unoszą.
- Dach płaski ma do wyboru papę i dwie blachy, bez dachówek. Płyta dachu pozostaje widoczna podczas układania.
- Wymiary modułów są założeniem wyglądu, nie danymi projektu.

## Sprawdzone

- Silnik edycji: 342 testy przeszły, 9 pominiętych. Nowe testy sprawdzają obrys na siedmiu domach: jedna powierzchnia,
  krawędzie po zewnętrznej stronie i zwrot do patrzącego.
- Android: 1383 testy w 165 klasach, 0 błędów, 3 pominięte. Lint bez błędów, 82 ostrzeżenia jak wcześniej.
- Architektura: 19 znanych niepowodzeń i 339 zaliczonych, tyle samo co w 1435.
- Emulator, wygląd filmowy: pas nad garażem z filarem i frontem balkonu ma jeden obrys i podpis „Cała ściana”; blacha
  trapezowa, blacha na rąbek i dachówka falista leżą na dachu jako prawdziwe bryły, a obrys idzie po połaci zwróconej
  do patrzącego.
- Nie obejrzano: papy i blachy na dachu płaskim. Nie sprawdzono na telefonie.
