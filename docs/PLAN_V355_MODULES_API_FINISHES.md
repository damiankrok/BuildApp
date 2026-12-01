# Plan v3.55 — moduły stolarki, kontrakt analizator ↔ API, wykończenia, Marcówki przez potok

Status: **PLAN** (2026-12-01, polecenie OWNER-a: „zrób kompletny plan, wdrażamy w następnym etapie”). Nic z tego
dokumentu nie jest jeszcze zrobione.

## 0. Uczciwy punkt wyjścia

Co w etapach MARCOWKI-AUDIT było **ogólne** (działa dla każdego domu):
- czapa pokrycia na ramie szczytowej (kompilator + reguła rekonstrukcji),
- wygląd Realistyczny z materiałów modelu, szkło, które nie prześwituje,
- animacja otwierania (Android) i pakowanie tylko domu startowego.

Co było **ręczne, tylko dla Marcówek** (decyzje OWNER-a wpisane przeze mnie, ze źródłem, ale *nie* przez analizator
ani API): barwy dachu, drewna i kominów, drzwi wejściowe z doświetlem, przeszklone drzwi garażu, pomost, dwie tafle
w oknach przesuwnych (`research/source-to-model/marcowki-audit/derive-v3542{2,3}.ts`). Analizator przy następnym
domu tego nie zrobi. Ten plan zamienia każdą z tych ręcznych decyzji w zdolność potoku i na końcu **usuwa je**.

Usterki widoczne na zrzutach z APK 1362 i ich przyczyny w kodzie:

| Usterka | Przyczyna |
|---|---|
| „Szarpane” krawędzie farby (drewno, ciemny szczyt) | `appearance/consumer.ts` rasteryzuje kontury na siatce 2 cm i **celowo** ich nie upraszcza (`simplifyLoop(loop, 0)`); kontury mają do 564 narożników — schodki 2 cm na skosach |
| „Wypustki” ~1 m po obu stronach domu przy okapie | ramę szczytową buduje się z 8 ścian `return-*` + deska szczytowa; ścianki piętra stoją po stronie **okapu** i `FOLLOW_ROOF` ścina je na wysokości okapu → 4 klocki 1,3 × 1 × 0,65 m, nic nie obramowuje trójkąta szczytu |
| Dziwne styki dachu i ścian | rama to nie jeden element, tylko składanka ścian i deski; styk ma szczeliny i uskoki |
| Spód „nie jest jednolitym podłożem” | płyty 0,34 m, tarasy 0,32 m, różne zasięgi; brak elementu fundamentu/cokołu |
| Okna bez podziałów, bez ruchu | model nie zna modułów; rejestr korekt API zna tylko `WINDOW/DOOR/GLAZED_DOOR/GARAGE_DOOR` + prostokąt, bez typu otwierania, podziałów, okien dachowych z rodzajem |
| Android zgaduje ruch | `OpeningMotion` wnioskuje zawias z położenia klamki — heurystyka w przeglądarce zamiast danych z modelu |

## 1. Zasada nadrzędna: jedno źródło prawdy dla analizatora, API i aplikacji

**Katalog modułów** (`packages/architecture/src/modules/`) jest jedynym miejscem, które definiuje, czym jest okno,
drzwi, okno dachowe itd. Z niego — automatycznie, nie ręcznie — powstaje:

1. typ w schemacie modelu (`Window.module`, `Door.module`, `Rooflight.module`),
2. kompilator geometrii modułu (rama, skrzydła, szyby, okucia jako osobne części z **własnymi id**),
3. **schemat JSON narzędzia i tekst promptu dla API** (API dostaje dokładnie to, co analizator umie przyjąć:
   nazwy typów, parametry, jednostki, zakresy, wartości wyliczeniowe),
4. walidator Zod odpowiedzi API (ten sam kształt — nie może się rozjechać z promptem),
5. dane ruchu w bundlu (oś, rodzaj, zakres) — Android je **odtwarza**, nie zgaduje.

Test architektury pilnuje, że prompt, schemat narzędzia, walidator i kompilator czytają ten sam katalog (hash katalogu
w każdym żądaniu i w każdej migawce).

## 2. Etapy

Każdy etap: test przyczyny, testy na **Marcówkach i co najmniej dwóch innych domach** (Bakopy, Ballina + jeden
ślepy, wybrany regułą przed wynikiem), APK, raport. Zakaz poprawek dobranych pod jeden dom.

### Etap A — Katalog modułów stolarki (model + kompilator)

Moduły (parametryczne: szerokość, wysokość, głębokość ościeżnicy, układ skrzydeł, materiały):

| Moduł | Parametry | Ruch w aplikacji |
|---|---|---|
| `WINDOW_FIXED` | kształt (prostokąt / trapez / trójkąt pod skosem), podział | brak |
| `WINDOW_SASH` | siatka skrzydeł (kolumny × rzędy, słupki, ślemię), rodzaj każdego: TURN, TILT, TURN_TILT, FIXED, strona zawiasu | rozwarcie / uchył |
| `BALCONY_DOOR` | jak okno, próg 0, 1–2 skrzydła | rozwarcie / uchył |
| `SLIDING_HS` | 2–4 tafle, schemat (A, C, …), która jedzie i w którą stronę | przesuw tafli **z ramą skrzydła** |
| `ENTRANCE_DOOR` | skrzydło + doświetla (lewe/prawe/naświetle), przeszklenie skrzydła | rozwarcie |
| `INTERIOR_DOOR` | skrzydło, strona, kierunek | rozwarcie |
| `GARAGE_SECTIONAL` | segmenty (liczba), prowadnice | zwijanie segment po segmencie |
| `ROOFLIGHT` | szer. × wys. na połaci, `CENTRE_PIVOT` / `TOP_HUNG` | obrót wokół osi środkowej / górnej, jak prawdziwe okno dachowe |

- Kompilator: `compileModule(module, host)` — rama i każde skrzydło jako osobna część (`WINDOW_SASH_FRAME[i]`,
  `WINDOW_GLASS[i]`, `HANDLE[i]`), jedno id elementu, stabilne id części.
- Migracja schematu 1.9 → 1.10: obecne `divisions/mullions/operations/assembly` mapowane na moduł bez zmiany
  geometrii (test: siatki identyczne dla modułów bez ruchu).
- Bundel: pole `motion` na części (oś w układzie renderu, rodzaj, zakres kąta/drogi). Android usuwa heurystykę
  klamki i `Indoors`; po stronie przeglądarki zostaje tylko odtwarzanie.

**Kryterium:** każdy moduł kompiluje się zamknięcie (audyt domknięcia), ruch z bundla otwiera na właściwą stronę
na 3 domach, okno dachowe uchyla się na połaci.

### Etap B — Kontrakt analizator ↔ API zbudowany z katalogu

- Rejestr korekt (`consult/correct/registry.ts`) dostaje operacje modułowe generowane z katalogu:
  `PLACE_MODULE`, `UPDATE_MODULE` (typ, parametry, układ skrzydeł, ramka w pikselach źródła), `PLACE_ROOFLIGHT`
  (połać, położenie, rozmiar, typ). Obecne `ADD/UPDATE_OPENING` stają się ich szczególnym przypadkiem.
- **API wie, jak analizator to odbierze:** w każdym żądaniu manifest kontraktu (wersja, hash katalogu, lista
  operacji z parametrami, jednostkami i tym, *co analizator zrobi* z każdą: „PLACE_ROOFLIGHT → otwór w połaci
  `roofId` na rzucie `footprint`, wypełniony modułem ROOFLIGHT; rozmiar w cm; położenie liczone od okapu”).
  Odpowiedź jest narzędziem w trybie `strict` z enumami z katalogu; Zod z tego samego katalogu.
- Wiązanie do źródła jak dziś (bramka źródła: ramka na oryginalnym obrazie, z ≥ 2), plus nowa bramka **układu**:
  słupki i ślemiona proponowanego modułu muszą być widoczne jako linie w ramce (inaczej moduł bez podziału).
- **Pętla potwierdzenia (readback):** analizator renderuje swoją interpretację tej samej elewacji z modułami
  i odsyła do API „to zbudowałem — co się nie zgadza?” (jest już `readback.ts`; rozszerzyć o moduły). Różnica wraca
  jako kolejne operacje, najwyżej 2 rundy, z limitem kosztu.
- Rodzaj otwierania: API czyta z elewacji/wizualizacji (klamki, linie skrzydeł, prowadnice HS); LOCAL wykrywa
  słupki. Gdy żadne nie rozstrzyga — `FIXED` jako jawne założenie (`ASSUMED`), nigdy zgadywanie po cichu.
- Koszt: budżet na bieg i dziennik żądań jak dziś (`cost.ts`, zaakceptowane odpowiedzi odtwarzane za 0 USD).

**Kryterium:** na Marcówkach potok sam (bez `derive-v3542*`) wstawia drzwi wejściowe z doświetlem, przeszklone
drzwi garażu, dwa HS i 3 okna dachowe; na dwóch innych domach liczba poprawnych modułów ≥ dziś, zero nowych
fałszywych.

### Etap C — Wykończenia bez schodków („wypełnienie jak w Paincie”)

- Granice farby wyrównywane do geometrii: krawędzie otworów, linie kondygnacji, skosy dachu, krawędzie ramy.
  Konturu z pikseli nie rysujemy wprost — dopasowujemy odcinki (prostopadłe / równoległe do skosu) i
  upraszczamy (Douglas–Peucker z przyciąganiem do linii cech), wspólna krawędź dwóch farb raz.
- **Wypełnienie lica:** jeśli kolor pokrywa ≥ 85 % pola lica ograniczonego cechami (np. trójkąt szczytu między
  ramą a balkonem), całe lico dostaje materiał — jak wiadro w Paincie. Kontur tylko tam, gdzie źródło naprawdę
  rysuje podział na licu.
- Wykończenie jako właściwość lica ściany (podział lica na pola), nie nakładka 3 mm przed ścianą — koniec
  z migotaniem i prześwitami na stykach.

**Kryterium:** ≤ 12 narożników na pole bez otworów; zgodność pól z elewacją ≥ dzisiejszej (0,95); brak schodków
na skosach (test: żaden odcinek krótszy niż 5 cm na krawędzi skośnej).

### Etap D — Rama szczytowa jako jeden element i czyste styki

- Rama szczytowa = jeden element `GABLE_FRAME` (zespół), ciągły od terenu (lub dachu przybudówki) po kalenicę,
  zgodnie z obrysem ze źródła; boczne „zwroty” idą **pod deską szczytową** (wierzch po spodzie deski), nie
  pod okap — znikają 4 klocki. Reguła ogólna w rekonstrukcji (`v2/emit.ts`, `assembly-closure.ts`).
- Audyt styków dach–ściana–rama w kompilatorze (szczeliny, uskoki > 1 cm na zewnątrz = błąd).

**Kryterium:** zero wypustek na 3 domach z ramą; audyt domknięcia bez nowych szczelin zewnętrznych.

### Etap E — Jednolite podłoże

- Element `FOUNDATION` (płyta fundamentowa / cokół) pod sumą obrysu budynku, jedna grubość i jeden spód; tarasy
  i pomosty stoją na nim lub obok, z własnym cokołem. Kamera nadal bez widoku od spodu (−10°).

**Kryterium:** spód jednej płaszczyzny pod całym domem; brak uskoków 2 cm.

### Etap F — Barwy i klasy wykończeń z analizatora (ogólnie)

- Odczyt palety z elewacji: średnia/mediana w masce każdej klasy (tynk, ciemny tynk, drewno, dachówka, blacha,
  szkło) zamiast `pal.* ?? domyślna`; API nazywa klasę wykończenia (deska pionowa, deska pozioma, tynk, dachówka
  płaska, blachodachówka, deska tarasowa), analizator mierzy barwę. Proweniencja `SOURCE_DERIVED` z ramką.
- Materiał dostaje **klasę wykończenia** (`finishClass`) w schemacie — potrzebną w etapie G.

**Kryterium:** barwy Marcówek z potoku w ±6 ΔE od dzisiejszych pomiarów ręcznych; ręczne decyzje E1–E3 usunięte.

### Etap G — Wyglądy z detalem (do wyboru, obok obecnych)

Nowy wygląd **„Szczegółowy”** (i wariant Realistyczny z detalem), sterowany `finishClass`:
- deski elewacyjne (pionowe/poziome, szczelina, rozstaw), deski tarasowe,
- dachówka (już jest generator pokrycia — rozszerzyć o profil i barwę z modelu),
- tynk (faktura: mapa normalnych / szum w shaderze), cegła, blacha na rąbek.

Realizacja: materiał Filamenta z mapowaniem trójplanarnym (bez UV w bundlu) + proceduralne mapy normalnych;
dachówki zostają geometrią. Prezentacja: bez zmiany geometrii, bez elementów na deskę (jak dachówki — jedna encja
na powierzchnię). Budżet klatek sprawdzony na telefonie.

**Kryterium:** przełączanie wyglądu bez przebudowy geometrii; ≥ 30 kl./s na telefonie OWNER-a.

### Etap H — Marcówki przez potok, nie ręką

- Bieg analizatora + API na stronie Marcówek z etapami A–F; wynik porównany właściwość po właściwości z v35423.
- Pliki `derive-v35422/23` i model owner-v35423 przechodzą do archiwum porównawczego; dom startowy = wynik potoku.
- Ślepy dom (nowy, wybrany regułą przed wynikiem) — ten sam potok, bez żadnej poprawki ręcznej.

**Kryterium:** Marcówki z potoku ≥ v35423 w każdej pozycji audytu 1:1; ślepy dom bez wypustek, schodków
i z modułami stolarki.

### Etap I — Aplikacja

- Ruch tylko z bundla (etap A); dotknięcie: drzwi, okna, HS, brama, okno dachowe.
- Wybór wyglądu „Szczegółowy”; kontrola na urządzeniu (skala 1,3, animacje wyłączone, klatki).

## 3. Kolejność i zależności

A → B (B potrzebuje katalogu) → C, D, E (niezależne, mogą iść równolegle) → F → G → H → I.
Pierwsze dostarczalne APK po A + D + E (widoczne: moduły, brak wypustek, równy spód); drugie po B + C + F; trzecie
po G + H.

## 4. Czego potrzebuję od OWNER-a

1. **Budżet API** na etapy B, F, H (biegi analizatora z API na 3–4 domach; dziś bieg ~0,05–0,25 USD, z pętlą
   potwierdzenia szacunkowo do 1 USD na dom) oraz klucz w środowisku sesji.
2. **Zgoda na zmianę schematu modelu 1.9 → 1.10** (moduły, `finishClass`, `FOUNDATION`) z migracją zapieczętowanych
   modeli.
3. Wybór domów regresyjnych (propozycja: Bakopy, Ballina + jeden ślepy z reguły).
4. Priorytet wyglądów w etapie G (deski / dachówka / tynk / taras — kolejność).
