# BuildApp 1416 · Śnieg, który naprawdę leży

Śnieg jest bryłą, nie białą farbą. Leży tam, gdzie pada z nieba: na dachu, garażu, kominach, balkonie, tarasie, płocie, trawniku i na budowie. Dane o pogodzie i panel opisuje osobna część 1416.

## Co widać

| Miejsce | Śnieg |
| --- | --- |
| Dach | gruba, lekko falująca warstwa z zaokrągloną krawędzią, wystaje kilka centymetrów poza okap; przy okapie grubsza i mniej równa; kalenica zaokrąglona, kosze wypełnione |
| Komin, lukarna, parapet garażu | własna czapa; śnieg podchodzi pod ścianę bez szpary |
| Okno dachowe | szyba i rama wolne, wokół miękki brzeg |
| Balkon, balustrada, płot, słupki, brama, furtka | płyta z nawisem, wałek na poręczy, czapki na słupkach; na bramie i furtce śnieg jedzie razem z nimi |
| Trawnik, ścieżka, podjazd, brzeg wyspy | jedna powierzchnia z łagodnymi falami, wyższa przy ścianach, z nawisem nad brzegiem |
| Pod okapem i balkonem | cieniej i nierówno, głębiej sucho |
| Budowa | dno wykopu, ławy, ściany fundamentowe, hałdy, płyta jako niski stopień, wierzchy murów i podłoga między nimi |

- Grubość idzie za `cover`, nie za niebem. Może świecić słońce, a śnieg leży.
- Poniżej ok. 3 cm są płaty z nierównym brzegiem, które się zrastają. Topnienie idzie tą samą drogą.
- Pełny opad rośnie ok. 5 s, kilka centymetrów ok. 2 s. Przy wyłączonych animacjach zmiana jest od razu.
- Suwak przesuwa tylko cel. Wygląd i siatki się przy tym nie przebudowują.
- Zdjęcie dachu lub piętra gotowego domu zabiera śnieg z tych części i nic nie dokłada w środku.
- Dotknięcie śniegu zaznacza to, co pod nim.
- Domownik, kot i pies stoją na śniegu, trochę w nim zapadnięci.
- Śnieg pokazuje tylko wygląd Kinowy, jak dotąd.
- **Fala dachówek.** Gdy dachówki podskakują, warstwa unosi się z falą, pęka na bryły i zostaje cienka, z łatami dachówek. Wraca po ok. 6–10 s. Fala od dotknięcia zrzuca więcej niż ta, którą dom puszcza sam. Lecące bryły i pył robi osobna część.

## Grubość na ekranie to założenie

Wzór: 0,5 m × (1 − e^(−cm/38)). To decyzja o wyglądzie, nie pomiar.

| Na dworze | 1 cm | 5 cm | 20 cm | 60 cm |
| --- | --- | --- | --- | --- |
| Na ekranie | 1,3 cm, płaty | 6 cm | 20 cm | 40 cm |

Wąskie rzeczy (poręcz, cienki mur) utrzymują mniej.

## Jak to działa

- `SnowGrid`: rzut z góry na gęstą siatkę (4,5 cm nad domem, 14 cm na działce). Najwyższa powierzchnia w punkcie dostaje śnieg, więc podłogi pod dachem go nie mają. Żadnych nazw domów ani współrzędnych.
- `SnowBody`: każda połączona powierzchnia to jedna poduszka. Grubość wynika z odległości od krawędzi, od ściany i w głąb osłony.
- `SnowRails`: wałki na tym, co za wąskie dla siatki.
- `SnowRenderer`: siatki powstają w tle raz na stan domu, potem zmienia się jeden parametr. W spoczynku nic się nie rysuje ani nie liczy.
- Każdy trójkąt pamięta właściciela. Dotyk śniegu szuka go promieniem na tych samych trójkątach. Identyfikatory się nie zmieniły.
- `SnowWaves`: śnieg dostaje te same czoła fali co dachówki, w tym samym miejscu kodu, i pamięta je jeszcze 10 s po zejściu z dachu. Unosi się wyżej niż najwyższa dachówka, więc nic nie przebija grubej warstwy.
- Materiał `snow` w dwóch wersjach: zwykłej i `snowpatches`, używanej tylko przy płatach i fali, bo jest droższa.
- Trawnik i podjazd nie są już przemalowywane na biało; przez płaty widać prawdziwą trawę.

## Liczby

| | |
| --- | --- |
| Trójkąty, gotowy dom | 71–114 tys. w sprawdzonych domach; główny dom 93 tys. |
| Trójkąty, etapy budowy | 18–146 tys. w ośmiu sprawdzonych domach, najwięcej przy ścianach fundamentowych i murach; ponad 150 tys. siatka robi się rzadsza |
| Rysowania | zwykle 5–8, najwyżej 12 |
| Generowanie na JVM, po rozgrzaniu | 0,15–0,4 s dom, do ok. 1 s budowa; pierwszy raz 0,5–1,3 s; w tle |
| Materiały | 105 + 115 KB |

## Sprawdzenie

- Po scaleniu z `main`: 973 testy JVM, 0 błędów, 4 pominięte. Lint: 0 błędów, 44 ostrzeżenia, tyle samo co w 1415. Testy urządzeniowe się kompilują, nie były uruchamiane.
- 15 nowych testów: brak śniegu pod dachem i w pokojach, pokryte połacie, brak widocznych szpar na brzegach, prosty okap, limit trójkątów na ponad 25 domach, dach zdjęty, wszystkie etapy budowy, działka prostokątna, okrągła i z cięciem, grubość rosnąca z `cover`, przeciąganie suwaka, dotyk śniegu trafiający w dach, wspólne czoła fali i dachówki pod uniesionym śniegiem.
- Wygląd oglądany w podglądzie Filamenta na komputerze, z tym samym kodem geometrii i tym samym materiałem: osiem domów, 1/3/5/20/60 cm, dzień, zmierzch, noc, wykop, płyta, mury. Poprawiano w kilku rundach, m.in. smugi na dachu, zęby na okapie, szwy na podłodze, szparę pod nawisem przy szczycie i za niebieską noc.
- Zdjęcia: katalog `snow1416` w scratchpadzie, poza repozytorium.

## Czego nie sprawdzono

- **W aplikacji nikt tego jeszcze nie widział.** Kod `SnowRenderer` tylko się kompiluje: wzrost, brama w ruchu, fala, dotyk, zdejmowanie dachu, zmiana działki i kałuże światła od lamp płotu nie były uruchamiane.
- Czasu klatki i czasu generowania na telefonie nie mierzono.
- Lampy na śniegu w nocy nie były w podglądzie.

## Czego brakuje

- Pod niskim balkonem zostaje czasem kawałek trawy o zbyt prostym brzegu.
- Ławka, głaz i poidło mają tylko pobielone wierzchy, bez czap. Korony drzew też.
- Parapety okien są bez śniegu, bo z góry zasłania je ściana.
- Po „Pokaż tylko element” i po zmianie wyglądu śnieg osiada od nowa (ok. 1 s).
- W „Żywym domu” fala rusza co 15 s, więc duży dach jest przez sporą część czasu w trakcie zasypywania. Siłę ustala jedna liczba, `SnowWaves.IDLE`.
- Gdy zmienia się etap budowy, śnieg znika i pada od nowa.
- Śladów stóp nie ma.
