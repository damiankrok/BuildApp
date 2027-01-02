# BuildPlan na iPhonie

Folder `apps/ios`. Zlecenie OWNER-a z 2027-01-01: „Zrob wersje na ios jak dokonczysz naprawę”.

## Jak to jest zbudowane

Jest jeden kod aplikacji. Ekrany, renderer, koszty, edycja i ogród to te same pliki Kotlin co na Androidzie; zadanie Gradle `appSources`
kopiuje je z `apps/android` przy każdym budowaniu, więc zmiana w aplikacji na Androida jest od razu zmianą na iPhonie.

| Część | Na Androidzie | Na iPhonie |
| --- | --- | --- |
| Ekrany | Jetpack Compose | Compose Multiplatform 1.9.3 |
| Dom w 3D | Filament 1.75.1, OpenGL | Filament 1.75.1, Metal (`app/Sources/FilamentGpu.mm`) |
| Silnik edycji domu | Node 26 w osobnym procesie | ten sam program w ukrytym `WKWebView`, też osobny proces (`engine/`) |
| Biblioteki `java.*`, `android.*`, `androidx.*` | system | zamienniki w `shared/src/iosMain/kotlin`, tylko to, czego aplikacja używa |
| Materiały | `assets/materials` | te same źródła skompilowane dla Metal (`app/materials`, `tools/materials.sh`) |
| Dźwięki | `.ogg` | te same nagrania jako `.m4a` (`app/sound`) |

`android-only.txt` wymienia pliki, które mają na iPhonie własny odpowiednik. Nowa funkcja na Androidzie, która sięga po nową część
systemu, zatrzyma budowanie na iPhone'a z nazwą tego, czego brakuje.

## Czym różni się od Androida

- Szklane przyciski są gładkie: bez rozmycia i załamania domu pod spodem. Dom rysuje się w osobnej warstwie Metal pod ekranami.
- Nie ma analizatora planów z linku i pliku; jego środowisko jest zbudowane dla Androida. Domy z aplikacji, szkic i edycja działają na tym
  samym silniku.
- Przypomnienia o przeglądach aplikacja zostawia telefonowi z góry, na godzinę 9:00 danego dnia.

## Budowanie

Potrzebny jest Mac z Xcode, Node 22, JDK 17 i XcodeGen.

```bash
npm ci
bash apps/ios/tools/filament.sh                                   # raz: biblioteki Filamenta
node apps/ios/tools/package.mjs --out apps/ios/app/Package        # raz przed xcodegen; potem robi to Xcode
cd apps/ios/app && xcodegen generate && open BuildPlan.xcodeproj
```

Na GitHubie robi to `.github/workflows/buildapp-ios.yml`: buduje dla symulatora i telefonu, otwiera aplikację w symulatorze, robi zdjęcia
ekranu po 5, 15, 30 i 60 s i zostawia niepodpisany plik IPA. Nie podpisuje i niczego nie publikuje. Instalacja na iPhonie wymaga podpisu
Apple: z własnym Apple ID przez Xcode albo z kontem Apple Developer przez TestFlight.

Na Linuksie sprawdza się sam Kotlin: `cd apps/ios && ./gradlew :shared:compileKotlinIosArm64`.

## Stan

- Kod wspólny i zamienniki kompilują się dla iPhone'a bez błędów.
- `FilamentGpu.mm` przechodzi sprawdzenie typów z prawdziwymi nagłówkami Filamenta; Foundation było przy tym zastąpione atrapą.
- Silnik edycji w przeglądarce (Chromium) i program z Androida dały te same odpowiedzi na 17 pytań i te same pliki domu.
- Liczby, daty, losowanie, sortowanie, ZIP i pliki porównane z prawdziwą Javą albo Pythonem. Różni się ostatnia cyfra `nextGaussian`
  i początek doby w dniu zmiany czasu w 1916 roku.
- **Nie zbudowano jeszcze całej aplikacji i nie uruchomiono jej na symulatorze ani na iPhonie.** Nie ma tu Maca.
