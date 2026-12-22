# BuildApp 1415 · Klawiatura w karcie „Dodaj koszt”

**Tej klawiatury nikt jeszcze nie widział na ekranie.** Kod kompiluje się, a pisanie, układ klawiszy i podpowiedzi są sprawdzone testami na komputerze. Wygląd, ruch, dotyk i haptyka czekają na sprawdzenie w złożonej wersji.

## Co się zmienia

- Nazwa, szukanie i nowa kategoria, ilość oraz notatka mają własną klawiaturę. Systemowa nie otwiera się w tej karcie, chyba że się o nią poprosi.
- Klawiatura wychodzi spod edytowanego pola i osiada na dole karty. Karta nie zmienia rozmiaru ani miejsca; rośnie tylko wtedy, gdy klawiatura z jednym polem by się w niej nie zmieściła. Pole leżące nisko podjeżdża nad klawisze.
- Klawiatura kwoty ma teraz to samo miejsce i ten sam rozmiar. Przejście kwota → nazwa → ilość zmienia klawisze w miejscu.
- Na czas pisania klawiatura zasłania dół karty razem z „Anuluj” i „Zapisz”. Wracają po „Gotowe” albo po cofnięciu.

## Klawisze

- Polski układ QWERTY, cztery rzędy, klawisze co najmniej 32 × 45 dp na ekranie 412 dp, bez martwych miejsc.
- Przytrzymanie litery daje ą ć ę ł ń ó ś ż ź. Dwa stuknięcia w Shift blokują wielkie litery. Początek zdania ma wielką literę sam, ale „szt.” zdania nie kończy.
- „123” ma cyfry, znaki i jednostki. „cm” po liczbie wpisuje się z odstępem: „25 cm”. Spacja wraca do liter.
- Przesuwanie po spacji przesuwa kursor. Przytrzymane kasowanie przyspiesza, potem usuwa całe słowa.
- Nad klawiszami są najwyżej trzy podpowiedzi: słowo z polskimi literami („lawy” → „ławy”), wcześniejsze nazwy, słowa z budowy. Nic nie poprawia się samo. Przy pustym polu i tekście w schowku pojawia się „Wklej”.
- Mały znak klawiatury po lewej włącza systemową, na przykład do dyktowania, do zamknięcia karty. Przytrzymany pokazuje „Zawsze systemowa”. Powrót: znak klawiatury na końcu pola.
- TalkBack i klawiatura sprzętowa zostają przy systemowym wprowadzaniu tekstu.

## Szybkość

Klawisze to jeden rysunek z własnym rozpoznawaniem dotyku. Litera zmienia pole i pasek podpowiedzi, nie całą kartę (szukanie kategorii odświeża też listę). Po zgaśnięciu klawisza nic nie pracuje co klatkę. Soczewka dotyku nie działa na literach, bo przerysowywałaby całą kartę przy każdym stuknięciu; na klawiaturze liczb została. Czasu od dotknięcia do litery nie zmierzono.

## Sprawdzone

- 879 testów, 0 błędów; lint: 0 błędów, 44 ostrzeżenia, żadne w plikach klawiatury; testy urządzeniowe się kompilują. Żaden z nich nie pisał w polach tej karty, więc nie było czego poprawiać.
- Przy czytaniu kodu poprawiono: zamykanie klawiatury po obrocie telefonu, brak płynnej zmiany liter na znaki po świeżym otwarciu i klawisz, który mógł zostać podświetlony.

## Granice

- Litera zapisuje się przy podniesieniu palca albo gdy dotknie drugi palec, nie przy samym dotknięciu.
- Nie ma pisania przesuwaniem, emoji ani autokorekty.
- „Szukaj w kosztach” na liście kosztów nadal używa klawiatury systemowej: to inny ekran.
- Kopiowanie i wklejanie po zaznaczeniu tekstu ma menu systemowe.
- Notatka dłuższa niż pięć wierszy przewija się w polu.
