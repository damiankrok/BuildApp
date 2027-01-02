# iPhone, etap 1: ten sam kod

Zlecenie: „Zrob wersje na ios jak dokonczysz naprawę.”

Zrobione: Kotlin całej aplikacji kompiluje się dla iPhone'a z tych samych plików co na Androidzie; rysowanie domu przez Metal; silnik edycji
w ukrytej stronie; materiały, dźwięki, ikona, teksty zgód, plik prywatności, projekt Xcode i przepis na budowanie na Macu w GitHubie.
Opis, różnice i dokładny stan sprawdzeń: [docs/IOS.md](../docs/IOS.md).

W aplikacji na Androida zmieniło się kilka miejsc zapisu bez zmiany działania (`KeyPad`, `CostPlanView`, `Massifs`, `CloudSea`, `SketchViewModel`,
`KeptData`), żeby ten sam kod przyjmował kompilator iPhone'a.

Niezrobione: pierwsze pełne budowanie i uruchomienie, podpis, TestFlight. Rozmyte szkło i analizator planów nie są w tej wersji.
