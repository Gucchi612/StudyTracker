# 資格学習管理アプリ「StudyTracker」

**現行正式リリース v1.4.0（2027-01-02）**

GitHubに[注釈付きタグ v1.4.0](https://github.com/Gucchi612/StudyTracker/tree/v1.4.0)を公開しました。対象は[リリースコミット `5ce7125`](https://github.com/Gucchi612/StudyTracker/commit/5ce7125efa88ba50b87799a6b92ff3b92289a73c)です。GitHub ReleasesでのJAR配布はありません。

v1.4.0では学習教材の管理、記録・タイマーの教材選択、教材別集計を利用できます。更新前に[DB移行とタイマーの注意点](#学習教材cr-004)を確認してください。[検証結果と公開後の照合](docs/04_test/test-results.md#v140-公開後の照合)を参照してください。

**公開済みの正式版 v1.3.1（2027-01-01）**

GitHubに[注釈付きタグ v1.3.1](https://github.com/Gucchi612/StudyTracker/tree/v1.3.1)を公開。対象は[リリースコミット `0a32e4f`](https://github.com/Gucchi612/StudyTracker/commit/0a32e4f379425faa14c36c6063eeff6d505ebfc1)。GitHub Releasesでの公開・JAR配布は行っていない。

CR-003の公開タグ `v1.3.0` はMaven版が1.2.0のままのコミットを指すため、タグを維持してv1.3.1で版情報を補正した。業務機能・依存関係・DB定義に変更はなく、v1.3.1までの利用ならV3適用後の追加移行は不要。[検証記録](docs/04_test/test-results.md#cr-003-補正候補版)を参照。

**正式リリース v1.2.0（2027-01-01）**

**正式リリース v1.1.0（2027-01-01）**

**初回正式リリース v1.0.0（2027-01-01 正式完了承認）**

StudyTrackerは、個人のPCで資格ごとの学習時間と試験予定を管理する日本語Webアプリです。起動後は[ダッシュボード](http://127.0.0.1:8080/)から資格を登録し、詳細画面で学習記録を追加します。

## 実装済み機能

| 画面 | 機能と使い方 |
|---|---|
| SCR-001 `/dashboard` | F-012 ダッシュボードで全資格の累計・今週・今月と資格ごとの進捗を確認 |
| SCR-002〜005 `/certifications` | F-001 登録、F-002 一覧、F-003 詳細、F-004 編集、F-005 削除。削除できるのは記録も教材もない資格のみ |
| SCR-006〜008 `/study-records` | F-006 登録、F-007 一覧・資格別絞り込み、F-008 編集、F-009 削除 |
| SCR-009 `/study-timer` | F-014 学習時間を計測し、結果を確認して登録 |
| 資格・ダッシュボード共通 | F-010 学習日基準の時間集計、F-011 達成率表示。日本時間の月曜始まり・暦月で集計し、100%超も表示 |

## 構成と検証バージョン

ブラウザ → Spring MVCのController → Service（業務処理・トランザクション）→ Repository → Docker Compose上のPostgreSQL。Javaはホストで実行し、ThymeleafがHTMLを生成する。Bootstrapはローカル配信。Flywayが資格・学習記録・資格アイコン・教材・教材画像の5表を管理し、HibernateがEntityを起動時に検証する。

- Java 21、Spring Boot 4.1.3、Spring Security 7.1.3、Thymeleaf 3.1.7.RELEASE、Bootstrap 5.3.8
- Spring Data JPA 4.1.3、Hibernate 7.4.15.Final、Flyway 12.4.0、PostgreSQL 17.12
- Maven 3.9.11、Wrapper 3.3.4、JUnit 6.0.3、MockMvc、Docker Engine 28.3.2、Compose 2.39.1

## 利用上の制約と安全性

**ログイン機能のない単独利用向け。** アプリとDBはループバック限定で使う。LANやインターネットへ公開しない。CSRF保護は利用者の識別や権限管理を行わない。`.env` と退避ファイルを共有・コミットしない。Volumeは再起動時の保存に使う。誤削除や端末故障に備え、別途[手動退避と隔離復元](#開発dbの手動退避と隔離復元tbd-017)の手順を確認する。

性能確認はmacOS・Chromeの単独利用、資格100件・記録1万件の範囲。復元の検証先は専用の隔離環境。既存DBへの上書き復旧は対象外。

## 関連資料

- [計画](docs/00_project/project-plan.md)・[タスクと承認履歴](docs/00_project/tasks.md)・[開発規約](AGENTS.md)
- [要件定義](docs/01_requirements/requirements.md)・[機能一覧](docs/01_requirements/feature-list.md)
- [構成](docs/02_basic-design/architecture.md)・[画面](docs/02_basic-design/screen-design.md)・[DB](docs/02_basic-design/database-design.md)
- [クラス設計](docs/03_detailed-design/class-design.md)・[処理設計](docs/03_detailed-design/process-design.md)
- [テスト計画](docs/04_test/test-plan.md)・[ケース](docs/04_test/test-cases.md)・[結果](docs/04_test/test-results.md)・[振り返り](docs/05_review/retrospective.md)

## 起動と停止（macOS）

リポジトリ直下で実行する。Docker Desktop、Compose v2（`--wait`対応）、Java 21、Git、Bash、OpenSSL、curlを使用する。JARと復元照合にはPython 3も必要。初回はイメージとMaven依存の取得にネット接続が必要。

### 初回環境構築

1. Docker Desktopを起動し、下記でローカルのDockerエンジンとJDKを確認する。プロジェクト内JDKがなければインストール済みのJDK 21をこのシェルで選ぶ。Javaが21以外、Dockerがリモート、ポートが他プロジェクトで使用中の場合は開始しない。
2. **新規環境のみ**、`.env` も既存のStudyTracker用Volumeもないと確認して `./scripts/init-env` を1回実行する。Git除外済みの `.env` を権限600で作成する。既存Volumeがあれば元の設定を使用し、紛失時は再生成せず復旧を依頼する。
3. 通常起動の手順へ進む。空のデータ領域の初回のみ `docker/init.sql` が両DB、4ロール、スキーマを準備する。既存Volumeでは再実行されない。アプリ起動時は通常・移行の両接続を確認後、Flywayがその環境の未適用分を適用し、Hibernateがスキーマを検証する。適用済みV1〜V4は変更しない。

```sh
docker context show
docker version
docker compose version
docker volume ls --filter label=com.docker.compose.project=studytracker
if [ -x .local/jdk/Contents/Home/bin/java ]; then
  export JAVA_HOME="$PWD/.local/jdk/Contents/Home"
else
  export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
fi
"$JAVA_HOME/bin/java" -version
lsof -nP -iTCP:5432 -iTCP:8080 -sTCP:LISTEN
```

### 通常起動・再起動

既存環境では次の起動コマンドの前に `docker compose ps -a` と `docker volume inspect --format '{{.Name}}' studytracker_pgdata` で対象を確認する。既存データがあるはずなのにVolumeがない場合は起動せずDockerコンテキストとプロジェクト名を確認する。

```sh
docker compose config --quiet &&
docker compose up -d --no-recreate --wait db &&
docker compose ps &&
./scripts/study run
```

DBがhealthy、アプリのプロファイルが `dev`、起動完了ログが出たら [トップ](http://127.0.0.1:8080/) を開く。

| 操作 | 手順 |
|---|---|
| アプリのみ再起動 | 起動端末でCtrl+C、終了を待って同じ起動コマンドを再実行 |
| DB再起動 | 両環境のアプリとテストを終了し `docker compose stop db && docker compose up -d --no-recreate --wait db`。healthy後にアプリを起動 |
| 通常停止 | アプリをCtrl+Cで終了後、他の利用がなければ `docker compose stop db`。停止確認は `docker compose ps -a` |

Composeプロジェクトは `studytracker`。両DBが同じNamed Volume `studytracker_pgdata`（論理名 `pgdata`、コンテナ内 `/var/lib/postgresql/data`）に永続化される。停止中も保持される。Volume削除・初期化・一括整理は行わない。誤削除に備えた退避は別途必要。

### DBの使い分け・自動テスト・JAR生成

| コマンド | 内部処理 | プロファイルと接続先 | 通常 / 移行ロール |
|---|---|---|---|
| `./scripts/study run` | `./mvnw spring-boot:run` | dev / studytracker | studytracker_app / studytracker_migration |
| `./scripts/study test` | `./mvnw test` | test / studytracker_test | studytracker_test_app / studytracker_test_migration |
| `./scripts/study package` | `./mvnw package`（テスト含む） | test / studytracker_test | 同上 |

DB起動後、テスト用アプリを止めて実行する。空のテスト用業務表を前提とするケースがある。既存データがあれば消さず、隔離方法を確認する。終了コード0、BUILD SUCCESS、失敗・エラー・スキップ0件を確認する。JARは `target/studytracker-1.4.0.jar`。生成時の接続先と起動時の接続先は別に選ぶ。

`scripts/study` はプロジェクト内JDKを優先し、`.env` から選択環境の通常・移行各3項目を読み込む。URLは `jdbc:postgresql://127.0.0.1:5432/<DB名>`。外部のSpring設定、Compose設定や同名環境変数で上書きしない。`.env` をシェルで実行しない。秘密を含む環境変数一覧、展開済みCompose設定、コンテナの全設定、トレースを表示・共有しない。

正式リリース用のJARはクリーンビルドを標準とする。検証対象のソースとpom.xmlを既存のビルド出力がない作業先に用意し、IDEの自動コンパイルと出力先を共有せず、上記のtest専用接続設定で全件試験とパッケージ作成を行う。JavaScriptの全件試験も実施する。採用するJARのファイル名・Manifestの版・SHA-256・起動結果を記録し、公開対象のソースと照合する。

JARの生成から起動までの例は[テスト用JARの起動](#jarの起動テスト用)を参照。

### JARの起動（テスト用）

通常起動中のアプリを止め、リポジトリ直下で次を実行する。プロジェクト内JDKがない場合は初回環境構築欄のJAVA_HOME設定を先に行う。テスト用DBで手動確認中は自動テストを並行実行しない。生成済みの同じJARを再起動する場合は `python3 -` 以降を実行する。開発用JARとして起動する場合のみ `profile = "test"` を `profile = "dev"` に変更する。削除の検証はtest限定。

```sh
docker compose up -d --no-recreate --wait db &&
./scripts/study package && python3 - <<'PYTHON'
import os, pathlib
env = {k: os.environ[k] for k in ('HOME','PATH','LANG','TMPDIR') if k in os.environ}
profile = "test"
keys = {profile.upper() + '_' + k for k in ('URL','USER','PASSWORD','MIGRATION_URL','MIGRATION_USER','MIGRATION_PASSWORD')}
for line in pathlib.Path('.env').read_text().splitlines():
    key, _, value = line.partition('=')
    if key in keys:
        env[key] = value
if profile not in ('dev', 'test') or not all(env.get(k) for k in keys):
    raise SystemExit('環境設定の不足')
env['SPRING_PROFILES_ACTIVE'] = profile
java = '.local/jdk/Contents/Home/bin/java'
if not os.access(java, os.X_OK):
    java = os.path.join(os.environ['JAVA_HOME'], 'bin/java')
os.execve(java, [java, '-jar', 'target/studytracker-1.4.0.jar'], env)
PYTHON
```

## ナビゲーションと資格アイコン（CR-003）

右上のメニューは×、背景、Escで閉じる。同じ資格名と試験予定日（未設定を含む）の組み合わせが複数あるときだけ登録順の連番が付く。連番は変更・削除で変わる場合がある。

資格登録・編集で任意のJPEGまたはPNG（2MiB以内、幅と高さが各4096px以内、1600万画素以下）を選ぶとプレビューできる。保存時に最大256×256pxのPNGに変換し、原本は残さない。編集時に選択しなければ維持し、「現在のアイコンを削除する」を選び更新すると共通画像に戻る。エラー後は画像を選択し直す。

## 学習教材（CR-004）

この作業ツリーの初回起動でV4が適用される。V3環境は起動前に `git show v1.3.1:README.md` の手順で退避し、隔離復元と照合を行う。以下の退避手順はV4適用後用。V4適用済みの環境では再適用しない。

- 共通メニューの「学習教材」から資格ごとに教材を登録する。資格は変更不可。同一資格内の同名教材には連番が付く。資格詳細には最新5件を表示。教材名検索と絞り込みは併用できる。
- 学習ステータスは手動で更新する。学習記録とタイマーの教材は任意。登録確認で選び直せる。教材詳細の集計と履歴にはその教材を指定した記録だけが入る。教材削除前に記録の指定を解除・変更し、資格削除前に記録と教材を整理する。
- 画像ファイルの入力上限は資格画像と同じ。長辺640px以内、最大1MiBのPNGに変換する。変更しなければ保持。教材URL・画像URLはHTTPS限定。ファイル・URL・削除の同時指定は不可。
- 外部画像はプレビュー・表示時にブラウザから直接通信し、配信元にIP等が伝わる。Refererを抑制しCSPを設定してもDNS解決後の宛先やリダイレクト先は完全には制御できない。信頼できる配信元の利用条件を確認し、秘密を含むURLは使用しない。サーバーでの取得は行わず退避対象はURLだけ。リンク切れ・オフライン時は標準画像で代替する。
- 旧タブの計測・送信状態を確認して閉じてから更新する。旧保存値だけならロック下で新版専用キーへ移行し、読戻し確認後に旧値を消す。両方あれば自動統合・削除をせず停止する。各タブの結果を控え、記録一覧で登録状況を確認し、重複送信を避ける。移行中断の表示が出たら、未登録と確認した場合のみ再開する。登録済みなら再送せず、結果を確認して破棄する。教材削除時は結果を保持し、登録時に再選択または明示解除する。


## 資格登録・一覧・詳細・編集（反復1〜2）

1. [トップ](http://127.0.0.1:8080/)の共通ナビゲーションから資格一覧（`GET /certifications`）へ進む。ID昇順で全件表示する。
2. 「資格を登録」（`GET /certifications/new`）で資格名・目標学習時間を入力する。予定日は任意。状態は未着手、結果は未受験から変更できる。
3. 「登録する」（`POST /certifications`）で詳細（`GET /certifications/{id}`）へ移動する。90分なら「1時間30分」と表示される。「資格一覧へ戻る」で同じ資格を確認する。
4. 一覧の「編集」または詳細の「資格を編集」から `GET /certifications/{id}/edit` を開く。資格名と予定日を確認して各項目を編集し、「更新する」で同じURLにPOSTする。更新後は詳細に戻る。「キャンセル」は変更を保存せず詳細へ戻る。

通常起動では開発DBに保存される。削除の確認には[テスト用JARの起動手順](#jarの起動テスト用)を使う。一覧の資格名から詳細を開くと、進捗と試験情報を確認できる。

## 学習記録の登録・一覧（反復3）

1. [学習記録一覧](http://127.0.0.1:8080/study-records)（SCR-006）を開く。資格がない場合は先に資格を登録する。
2. 「学習記録を登録」（SCR-007、`GET /study-records/new`）で資格と学習方法を選び、学習日と時間を入力する。資格詳細から開くとその資格が初期選択される。登録前は別資格に変更できる。
3. 学習日は日本時間の今日以前、時間は1件につき1〜1,440分。メモは任意で改行を含め1,000文字以内。登録（`POST /study-records`）後は選択した資格の一覧へ移る。キャンセルは呼出元に戻る。
4. 「絞り込む」で資格別に確認し、「全件に戻す」で解除する。学習日降順、同日は記録ID降順で50件ずつ表示する。`certificationId` は資格ID、`page` は1始まりのページ番号。

同一内容の記録も別件として保存される。開発DBでは残してよいデータで確認する。資格詳細を開き直すと最新の集計が表示される。

## 学習記録の編集・削除（反復4）

1. [学習記録一覧](http://127.0.0.1:8080/study-records)で資格と記録IDを確認する。「編集」から学習日、時間、メモ、学習方法を変更できる。所属資格は変更できない。
2. 「更新する」で一覧に戻る。「キャンセル」は保存しない。いずれも資格の絞り込みとページ番号を維持し、日付変更で並びが変わっても移動先を追跡しない。
3. 「削除」で資格・学習日・時間・記録IDを確認する。取消時は送信されない。承諾すると対象の1件だけが削除され、元のページがなくなれば最後の有効なページへ戻る。削除の動作確認には、消してよい検証用の記録を使う。
4. JavaScriptや確認ダイアログを利用できない場合は削除できない。確認を求める通知が出た場合は一覧を開き直し、最新の内容を確認する。

## 資格削除（反復5）

### 資格削除の確認

1. 起動ログのプロファイルが `test` であることを確認し、[資格一覧](http://127.0.0.1:8080/certifications)から検証用資格を新規登録する。以降はそのIDだけを操作する。
2. 詳細の「資格を削除」で資格名・重複時の連番・試験予定日を確認する。取り消して再読込し、資格が残ることを確認する。
3. その資格に記録を1件登録し、詳細で資格削除を承諾する。「学習記録があるため削除できません」と表示され、資格と記録が残ることを確認する。
4. 学習記録一覧でその記録だけを削除し、再び詳細で資格削除を承諾する。一覧で成功通知と対象資格の消失を確認する。Ctrl+Cでアプリを止める。

## 月間学習カレンダー（F-013、v1.1.0で追加）

1. ダッシュボードの全資格サマリーの下に、日本時間の今月が表示される。左右の矢印で月を移動し、「今月」で戻る。未来日は選択できない。
2. 資格名・予定日・重複時の連番を確認して「絞り込む」を押す。「すべての資格」で解除する。選択した月と資格の学習日数・時間はカレンダー内に表示され、上のサマリーと下の資格別進捗は変わらない。
3. 日付にポインターを合わせるかTabで移動すると、曜日と合計時間を確認できる。クリック、Enter、タップで下に明細が開く。記録IDの降順で50件ずつ表示し、合計は全ページ分。別の日を選ぶと先頭ページに戻り、月・資格の変更で閉じる。

## 資格別の進捗と試験情報（反復6）

[起動手順](#jarの起動テスト用)に従ってテスト用JARを起動し、検証用資格だけで確認する。

1. 目標120分、試験予定日を明日、未受験で登録する。詳細で累計・今週・今月が各0分、達成率0%、残り1日を確認する。
2. 今日の記録を60分登録し、資格一覧から同じ資格を開く。各1時間、50%になる。目標を90分に編集すると67%になる。
3. 試験結果を合格にすると残り日数に代わって合格を表示する。未受験に戻すと日付で再判定する。
4. 記録を今週にも今月にも含まれない過去の日付に移し、108分に編集する。累計1時間48分、今週・今月は0分、120%になる。記録を削除すると各0分、0%に戻る。検証用資格を削除して停止する。

集計は日本時間の学習日を基準に月曜〜日曜、暦月、全期間を対象とする。全資格の集計はダッシュボードに表示する。

## ダッシュボード（反復7）

[トップ](http://127.0.0.1:8080/)は [ダッシュボード](http://127.0.0.1:8080/dashboard) に移動する。共通ナビゲーションから資格一覧・学習教材・学習記録一覧・ダッシュボード・学習タイマーを開ける。全資格の学習時間と資格ID順の進捗を表示する。各行から資格詳細に移動できる。

動作確認には[テスト用JAR](#jarの起動テスト用)を使う。

1. 資格0件なら全体各0分と資格登録案内を確認。「資格一覧へ」から目標120分の同名資格を2件登録し、識別連番と記録なし・0%を確認する。
2. 今日の記録をそれぞれ60分・150分登録する。全体各3時間30分、各資格50%・125%を確認。行を開き、資格名・連番・達成率・試験状況を詳細と照合する。
3. 記録の学習日や時間、資格の目標や試験結果を変更して再表示する。検証用の記録と資格のみを順に削除し、合計と表示行を確認する。

## 疎通確認・停止

別ターミナルで次を実行すると、CSSのGET相当のHEADは200、トークンなしPOSTは403。停止は起動側でCtrl+C、その後 `docker compose stop db`。通常停止ではVolumeを削除しない。

```sh
curl -I http://127.0.0.1:8080/vendor/bootstrap/bootstrap.min.css
curl -i -X POST http://127.0.0.1:8080/vendor/bootstrap/bootstrap.min.css
```

## 開発DBの手動退避と隔離復元（TBD-017）

**STEP 9でPostgreSQL 17.12の専用隔離環境への復元を確認済み。** 開発DBの業務スキーマ `study` 全体が対象。テストDB、他スキーマ、クラスタのロール定義・パスワード・DB単位の設定は対象外。既存DBへの復元には使用しない。元の環境へ戻す作業は影響確認、事前退避と別途承認が必要。

### 1. 退避元の確認

アプリ、テスト、外部からの更新、マイグレーションを止め、DBだけを稼働させる。リポジトリ直下で `docker context show`、`docker compose ps` を確認。ローカルの studytracker / db がhealthyで、他の接続者がいない時間帯に実施する。専用の `/bin/bash` を開き、以下のブロックを同じシェルで順番に実行する。エラー・不一致時は中止。途中の行だけを再実行しない。

```bash
set +x
set -euo pipefail
umask 077
test -z "${DOCKER_HOST:-}"
case "$(docker context inspect --format '{{.Endpoints.docker.Host}}')" in
  unix://*) ;; *) exit 1 ;;
esac
src=$(docker compose ps -q db)
test -n "$src"
test "$(docker inspect -f '{{.Config.Image}} {{.State.Health.Status}}' "$src")" = 'postgres:17 healthy'
test "$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/var/lib/postgresql/data"}}{{.Name}}{{end}}{{end}}' "$src")" = studytracker_pgdata
image=$(docker inspect -f '{{.Image}}' "$src")
source_sql() {
  docker exec -i -e PGOPTIONS=-cdefault_transaction_read_only=on "$src" psql -XqAtw -v ON_ERROR_STOP=1 -U studytracker_migration -d studytracker "$@"
}
identity="select current_database(),current_user,session_user,current_setting('server_version_num')::int/10000"
test "$(source_sql </dev/null -c "$identity")" = 'studytracker|studytracker_migration|studytracker_migration|17'
test "$(source_sql </dev/null -c "select count(*) from pg_tables where schemaname='study' and tableowner=current_user and tablename in ('certifications','study_records','certification_icons','learning_materials','learning_material_images','flyway_schema_history')")" = 6
test "$(source_sql </dev/null -c "select count(*) from study.flyway_schema_history where version in ('1','2','3','4') and success")" = 4
test "$(source_sql </dev/null -c "select count(*) from study.flyway_schema_history where not success")" = 0
test "$(source_sql </dev/null -c "select count(*) from pg_stat_activity where datname=current_database() and pid<>pg_backend_pid()")" = 0
source_sql </dev/null -c "select version,checksum,success from study.flyway_schema_history order by installed_rank"
docker exec "$src" pg_dump --version
docker exec "$src" pg_restore --version
```

V1〜V4が成功、失敗行なし、両ツールは17系であることを確認。コンテナ内のローカルソケットを使用し `-w` でパスワード入力を禁止。認証失敗時は方式を緩めず中止する。移行ロールにはCONNECT、スキーマUSAGE、業務表・履歴・シーケンスの読取と表ロックに必要な権限があり、対象の所有者として退避する。通常ロールへの追加付与や初期構築管理者の常用はしない。

### 2. 照合基準の作成

同一の基準日・タイムゾーン・順序で比較する。業務行は端末に表示せず全列（ID、外部キー、メモ、監査日時を含む）をJSON化し、件数とSHA-256を比較する。履歴は全列、制約・索引は定義、採番は最終値と使用済みフラグを含める。比較ファイルも機密扱いとする。

```bash
day=$(TZ=Asia/Tokyo date +%F)
study_manifest() {
  "$1" -v ref="$day" <<'SQL'
SET TIME ZONE 'UTC';
SET DateStyle = 'ISO, YMD';
SELECT 'certifications',count(*),encode(sha256(convert_to(coalesce(json_agg(c ORDER BY id)::text,'[]'),'UTF8')),'hex')
FROM study.certifications c;
SELECT 'study_records',count(*),encode(sha256(convert_to(coalesce(json_agg(r ORDER BY id)::text,'[]'),'UTF8')),'hex')
FROM study.study_records r;
SELECT 'materials',count(*),encode(sha256(convert_to(coalesce(json_agg(m ORDER BY id)::text,'[]'),'UTF8')),'hex')
FROM study.learning_materials m;
SELECT 'material_image',material_id,encode(sha256(coalesce(image_data,convert_to(image_url,'UTF8'))),'hex'),image_url IS NULL
FROM study.learning_material_images ORDER BY material_id;
SELECT 'material_seq',last_value,is_called FROM study.learning_materials_id_seq;
SELECT 'material_orphans',count(*) FROM study.study_records r LEFT JOIN study.learning_materials m
ON (m.certification_id,m.id)=(r.certification_id,r.material_id) WHERE r.material_id IS NOT NULL AND m.id IS NULL;
SELECT 'image_orphans',count(*) FROM study.learning_material_images i LEFT JOIN study.learning_materials m
ON i.material_id=m.id WHERE m.id IS NULL;
SELECT 'owner_orphans',count(*) FROM study.learning_materials m LEFT JOIN study.certifications c
ON c.id=m.certification_id WHERE c.id IS NULL;
SELECT 'icons', certification_id, encode(sha256(image_data),'hex') FROM study.certification_icons ORDER BY certification_id;
SELECT 'icon_orphans',count(*) FROM study.certification_icons i LEFT JOIN study.certifications c
ON c.id=i.certification_id WHERE c.id IS NULL;
SELECT 'flyway',count(*),encode(sha256(convert_to(coalesce(json_agg(h ORDER BY installed_rank)::text,'[]'),'UTF8')),'hex')
FROM study.flyway_schema_history h;
SELECT 'schema',pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname='study';
SELECT relname,relkind,pg_get_userbyid(relowner) FROM pg_class
WHERE relnamespace='study'::regnamespace ORDER BY relname;
SELECT conname,convalidated,pg_get_constraintdef(oid) FROM pg_constraint
WHERE connamespace='study'::regnamespace ORDER BY conname;
SELECT indexname,indexdef FROM pg_indexes WHERE schemaname='study' ORDER BY indexname;
SELECT 'qualification_seq',last_value,is_called FROM study.certifications_id_seq;
SELECT 'record_seq',last_value,is_called FROM study.study_records_id_seq;
SELECT 'orphans',count(*) FROM study.study_records r LEFT JOIN study.certifications c
ON c.id=r.certification_id WHERE c.id IS NULL;
WITH p AS (SELECT date_trunc('week', :'ref'::date::timestamp)::date AS mon,
                  date_trunc('month', :'ref'::date::timestamp)::date AS first_day)
SELECT c.id,coalesce(sum(duration_minutes),0),
       coalesce(sum(duration_minutes) FILTER (WHERE study_date>=mon AND study_date<mon+7),0),
       coalesce(sum(duration_minutes) FILTER (WHERE study_date>=first_day AND study_date<first_day+interval '1 month'),0)
FROM study.certifications c CROSS JOIN p LEFT JOIN study.study_records r ON r.certification_id=c.id
GROUP BY GROUPING SETS ((c.id),()) ORDER BY c.id NULLS LAST;
SQL
}
```

### 3. バックアップ取得

保存先は暗号化されたローカル領域の本人専用ディレクトリ。以下はホーム直下が同期・共有・Git管理の対象外である場合の例。ディレクトリ700・ファイル600とし、Git除外パターンに依存せず作業ツリー外に保存する。カスタム形式自体には暗号化を期待しない。

```bash
backup_dir=$(mktemp -d "$HOME/studytracker-backup.XXXXXXXX")
backup_dir=$(cd "$backup_dir" && pwd -P)
case "$backup_dir/" in "$(pwd -P)/"*) exit 1 ;; esac
if git -C "$backup_dir" rev-parse --is-inside-work-tree >/dev/null 2>&1; then exit 1; fi
archive="studytracker-dev-$(date -u +%Y%m%dT%H%M%SZ).dump"
printf '%s\n' "$day" > "$backup_dir/jst-date"
study_manifest source_sql > "$backup_dir/before"
docker exec "$src" pg_dump -w -U studytracker_migration -d studytracker -Fc -n study \
  > "$backup_dir/$archive.partial"
test -s "$backup_dir/$archive.partial"
docker exec -i "$src" pg_restore --list < "$backup_dir/$archive.partial" > "$backup_dir/toc"
for table in certifications study_records certification_icons learning_materials learning_material_images flyway_schema_history; do
  grep -q "TABLE DATA study $table " "$backup_dir/toc"
done
for seq in certifications_id_seq study_records_id_seq learning_materials_id_seq; do
  grep -q "SEQUENCE SET study $seq " "$backup_dir/toc"
done
grep -q 'FK CONSTRAINT study ' "$backup_dir/toc"
grep -q 'INDEX study idx_study_records_certification_id_study_date ' "$backup_dir/toc"
grep -q 'INDEX study idx_study_records_study_date ' "$backup_dir/toc"
study_manifest source_sql > "$backup_dir/after"
cmp -s "$backup_dir/before" "$backup_dir/after"
mv "$backup_dir/$archive.partial" "$backup_dir/$archive"
(cd "$backup_dir" && shasum -a 256 "$archive" before jst-date > SHA256SUMS && shasum -a 256 -c SHA256SUMS)
printf '退避先 %s\n' "$backup_dir"
```

終了コード0、空でない確定ファイル、目録の対象一致、退避前後の一致、ハッシュ照合成功を確認する。`toc` でスキーマ、表、データ、IDENTITYシーケンス、主キー・外部キー、索引、ACLを確認。CHECKやNOT NULLは表定義に含まれる場合がある。目録だけで復元成功とは判定しない。失敗時の部分ファイルや検証未完了の世代は使用せず、新しいディレクトリでやり直す。ダンプ、照合ファイル、エラー詳細を共有・コミットしない。

### 4. 隔離先の準備と復元

直前の退避から同じ専用シェルで続ける。照合時はPostgreSQL 17が5件の列挙値CHECKで型変換の位置を変更する場合がある。後述のPythonで許容する2表記以外は中止する。自分で作成し保護してきた退避だけを使用する。既存のComposeサービスには復元しない。退避元と同じローカルイメージIDを用い、専用の一時コンテナ・専用DB・外部通信なし・ポート公開なし・データはtmpfsとする。Docker Desktopの空きメモリを確認する。tmpfsは停止で消えるため、必要な確認を停止前に完了する。

```bash
(cd "$backup_dir" && shasum -a 256 -c SHA256SUMS)
test "$day" = "$(cat "$backup_dir/jst-date")"
marker=$(uuidgen)
dst=$(docker run -d --rm --network none --log-driver none --label "studytracker.verify=$marker" \
  --tmpfs /var/lib/postgresql/data:rw,size=512m \
  -e POSTGRES_USER=restore_admin -e POSTGRES_DB=studytracker_restore_check \
  "$image" sh -ec 'export POSTGRES_PASSWORD="$(cat /proc/sys/kernel/random/uuid)"
    exec docker-entrypoint.sh postgres -c listen_addresses=')
printf '検証先ID %s 識別ラベル %s\n' "$dst" "$marker"
verify_target() {
  test -n "$dst" && test "$src" != "$dst" &&
  test "$(docker inspect -f '{{.Id}} {{.Image}} {{.HostConfig.NetworkMode}} {{index .Config.Labels "studytracker.verify"}}' "$dst")" = "$dst $image none $marker" &&
  test "$(docker inspect -f '{{index .HostConfig.Tmpfs "/var/lib/postgresql/data"}}' "$dst")" = 'rw,size=512m' &&
  test "$(docker inspect -f '{{range .Mounts}}{{if ne .Type "tmpfs"}}unsafe{{end}}{{end}}OK' "$dst")" = OK
}
verify_target || exit 1
for attempt in {1..60}; do
  if docker exec "$dst" sh -c 'test "$(cat /proc/1/comm)" = postgres && pg_isready -q -U restore_admin -d studytracker_restore_check'; then
    break
  fi
  sleep 1
done
docker exec "$dst" sh -c 'test "$(cat /proc/1/comm)" = postgres && grep -q " /var/lib/postgresql/data tmpfs " /proc/mounts'
target_sql() {
  verify_target || return 1
  docker exec -i "$dst" psql -XqAtw -v ON_ERROR_STOP=1 -U restore_admin -d studytracker_restore_check "$@"
}
test "$(target_sql </dev/null -c "$identity")" = 'studytracker_restore_check|restore_admin|restore_admin|17'
test "$(target_sql </dev/null -c "select count(*) from pg_namespace where nspname not like 'pg_%' and nspname not in ('public','information_schema')")" = 0
test "$(target_sql </dev/null -c "select count(*) from pg_class where relnamespace='public'::regnamespace")" = 0
```

新規クラスタの管理者は `restore_admin`。初期秘密はコンテナ内部だけで生成し、アプリの接続先や `.env` は変更しない。次の2ロールは所有者とACLの再現用に隔離先だけでNOLOGINとして作る。移行ロールのDB作成権限は与えず、専用DB内のスキーマ作成権限だけを一時付与する。

```bash
target_sql <<'SQL'
CREATE ROLE studytracker_migration NOLOGIN NOINHERIT;
CREATE ROLE studytracker_app NOLOGIN NOINHERIT;
REVOKE ALL ON DATABASE studytracker_restore_check FROM PUBLIC;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE studytracker_restore_check TO studytracker_app, studytracker_migration;
GRANT CREATE ON DATABASE studytracker_restore_check TO studytracker_migration;
ALTER DATABASE studytracker_restore_check SET search_path TO study;
SQL
verify_target || exit 1
test "$(target_sql </dev/null -c "$identity")" = 'studytracker_restore_check|restore_admin|restore_admin|17'
test "$(target_sql </dev/null -c "select to_regnamespace('study') is null")" = t
(cd "$backup_dir" && shasum -a 256 -c SHA256SUMS)
docker exec -i "$dst" pg_restore -w -U restore_admin -d studytracker_restore_check \
  --role=studytracker_migration --no-owner --single-transaction --exit-on-error \
  < "$backup_dir/$archive"
target_sql </dev/null -c 'REVOKE CREATE ON DATABASE studytracker_restore_check FROM studytracker_migration'
```

復元先は固定DB。新規DB作成・既存オブジェクト削除・ACL省略のオプションは使わない。`--no-owner` と `--role` により移行ロールで作成し、元の所有者と一致することを次で確認する。異常時は復元を続行せず、既存環境での再試行や権限拡大を避ける。役割と権限は検証用でありログイン秘密は復元しない。

### 5. 復元結果の判定

```bash
study_manifest target_sql > "$backup_dir/restored"
# PostgreSQL 17が再生成する列挙型CHECKの2表記だけを許容する。
python3 - "$backup_dir" <<'PYTHON'
from pathlib import Path
import sys
root = Path(sys.argv[1])
expected = {
    'ck_certifications_result': ('result', 'NOT_TAKEN PASSED FAILED'),
    'ck_certifications_status': ('status', 'NOT_STARTED IN_PROGRESS COMPLETED'),
    'learning_materials_material_type_check': ('material_type', 'REFERENCE_BOOK WORKBOOK UDEMY YOUTUBE WEBSITE PAST_EXAM OTHER'),
    'learning_materials_status_check': ('status', 'NOT_STARTED IN_PROGRESS COMPLETED'),
    'ck_study_records_category': ('category', 'TEXTBOOK VIDEO_COURSE PRACTICE MOCK_EXAM HANDS_ON OTHER')
}
def checked(name):
    rows = (root / name).read_text().splitlines()
    seen = set()
    for i, row in enumerate(rows):
        key = row.partition('|')[0]
        if key not in expected:
            continue
        column, values = expected[key]
        terms = ["'" + value + "'::character varying" for value in values.split()]
        prefix = f"{key}|t|CHECK ((({column})::text = ANY ("
        array = "(ARRAY[" + ", ".join(terms) + "])::text[]"
        elements = "ARRAY[" + ", ".join("(" + t + ")::text" for t in terms) + "]"
        if key in seen or row not in (prefix + array + ")))", prefix + elements + ")))"):
            raise SystemExit("列挙制約不一致")
        seen.add(key)
        rows[i] = key
    if seen != expected.keys():
        raise SystemExit("列挙制約不足")
    return rows
if checked("before") != checked("restored"):
    raise SystemExit("復元照合不一致")
PYTHON
grep -qx 'material_orphans|0' "$backup_dir/restored"
grep -qx 'image_orphans|0' "$backup_dir/restored"
grep -qx 'owner_orphans|0' "$backup_dir/restored"
grep -qx 'icon_orphans|0' "$backup_dir/restored"
grep -qx 'orphans|0'  "$backup_dir/restored"
target_sql <<'SQL'
SELECT version, checksum, success FROM study.flyway_schema_history ORDER BY installed_rank;
SELECT conname, convalidated, pg_get_constraintdef(oid) FROM pg_constraint
WHERE connamespace='study'::regnamespace ORDER BY conname;
SELECT indexname, indexdef FROM pg_indexes WHERE schemaname='study' ORDER BY indexname;
SELECT table_name,column_name,is_nullable,is_identity FROM information_schema.columns
WHERE table_schema='study' ORDER BY table_name,ordinal_position;
SELECT grantee, table_name, privilege_type FROM information_schema.table_privileges
WHERE table_schema='study' AND grantee<>'studytracker_migration' ORDER BY 1,2,3;
SELECT has_schema_privilege('studytracker_app','study','USAGE'),
       has_schema_privilege('studytracker_app','study','CREATE'),
       has_database_privilege('studytracker_migration',current_database(),'CREATE');
SQL
```

- 照合用Pythonの終了コード0（列挙値CHECKの配列全体・各要素への型変換は定義を固定して照合し、それ以外は全行一致）、孤児0件、V1〜V4の成功とchecksum一致、主キー・CHECK・NOT NULL・IDENTITY・記録のON DELETE RESTRICTと画像のON DELETE CASCADE、IDX-003〜006とFlyway索引を照合する。未検証の制約がないことも確認する。
- 業務表・履歴・シーケンス・スキーマの所有者は移行ロール。通常ロールの表権限は業務5表のSELECT・INSERT・UPDATE・DELETEだけ。履歴への権限なし。最後の照会は `t|f|f`。DB管理者名・DB名とログイン可否は意図した差分。
- `before` と `restored` の一致で資格別画像のハッシュ・業務データ全列・履歴・採番状態、資格ID別および全体の累計・週・月を確認。集計は退避時の固定JST日付、最終行は全体。次の試験は一致確認後の隔離先限定。元のDBでは採番を試さない。

```bash
test "$(target_sql </dev/null -c "$identity")" = 'studytracker_restore_check|restore_admin|restore_admin|17'
target_sql <<'SQL'
BEGIN;
SET LOCAL ROLE studytracker_app;
DO $$
DECLARE
  cid bigint;
  rid bigint;
  cmax bigint := coalesce((SELECT max(id) FROM study.certifications),0);
  rmax bigint := coalesce((SELECT max(id) FROM study.study_records),0);
BEGIN
  INSERT INTO study.certifications(name,target_minutes,status,result,created_at,updated_at)
  VALUES ('復元検証',60,'NOT_STARTED','NOT_TAKEN',now(),now()) RETURNING id INTO cid;
  INSERT INTO study.study_records(certification_id,study_date,duration_minutes,category,created_at,updated_at)
  VALUES (cid,current_date,1,'OTHER',now(),now()) RETURNING id INTO rid;
  IF cid<=cmax OR rid<=rmax THEN RAISE EXCEPTION '採番不整合'; END IF;
END $$;
ROLLBACK;
SQL
```

採番に欠番があってもよい。両IDが既存最大値を超え、関連付けて登録できることを確認。ROLLBACKで試験行は残らないが、消費したシーケンスは戻らない。空の退避での一致と、実データを含む復元確認は区別して記録する。

### 6. 隔離環境の終了

判定を記録したら以下を実行。停止すると `--rm` により今回の検証コンテナだけが終了・除去される。元のCompose、Volume、退避ファイルは残す。

```bash
verify_target || exit 1
docker stop "$dst"
docker ps -a --filter "label=studytracker.verify=$marker"
docker compose ps -a
```

中断でシェルが閉じた場合は記録した完全なIDと識別ラベル、イメージ、network none、tmpfs、既存Volume未接続を個別確認し、その検証IDだけを停止する。対象が不明なら停止せず調査する。失敗理由・照合項目の合否・件数だけを記録し、再試行は新しい隔離先で行う。

参考資料は [PostgreSQL 17 pg_dump](https://www.postgresql.org/docs/17/app-pgdump.html)、[pg_restore](https://www.postgresql.org/docs/17/app-pgrestore.html)、[Docker tmpfs](https://docs.docker.com/engine/storage/tmpfs/)、[ネットワーク分離](https://docs.docker.com/engine/network/drivers/none/)。

## 障害時の切り分け

最初に失敗した段階と終了コードを確認する。ログは手元で必要部分だけ確認し、秘密、接続文字列、SQL入力値、業務データを記録・転送しない。原因不明のまま再初期化や権限緩和をしない。

| 事象 | 確認箇所と対応 |
|---|---|
| Docker Desktop未起動 | `docker version` にServerがない、ソケット接続不可ならDesktopを起動して待つ。`docker context show` が想定外ならそのまま作業しない。 |
| PostgreSQL起動失敗 | `docker compose config --quiet` で設定を検証。`docker compose ps -a` と `docker compose logs --tail 30 db` を手元で確認し、空き容量・既存Volume・イメージのメジャー版・初期化中断を切り分ける。中途状態のVolumeに初期SQLを再投入しない。 |
| ポート競合 | `lsof -nP -iTCP:5432 -iTCP:8080 -sTCP:LISTEN` で所有者を確認。自分が起動した重複プロセスのみ通常停止。他プロジェクトの停止、無断のポート変更はしない。 |
| Java版不一致 | `"$JAVA_HOME/bin/java" -version` と `./mvnw -v` で21を確認。スクリプトは `.local/jdk/Contents/Home` が優先。シェル限定で正しいJDKを選ぶ。 |
| DB接続不備 | DBのhealthy、`.env` の存在・権限、対象6キーの不足、起動時の環境を確認。認証失敗なら初回生成時の秘密との一致を管理者に確認。既存Volumeに対して再生成しない。 |
| 誤接続防止で拒否 | dev/testの単独指定、通常と移行のURL・ロール、実DB名・current_user・session_userを照合。localhost表記や追加URL引数、外部設定の上書きも確認。許可リスト・事前検証は維持。 |
| Flyway失敗 | `docker compose exec -T db psql -Xw -U studytracker_migration -d studytracker -c 'SELECT version,checksum,success FROM study.flyway_schema_history ORDER BY installed_rank'` で確認。testならロールとDB名の両方をtest用にする。接続拒否・権限・履歴不一致・DDL失敗を分け、V1〜V4の編集、履歴の直接更新、clean・repairを行わない。 |
| アプリ起動失敗 | 8080、JDK、JARの生成成功・ファイル名、プロファイル、最初の例外を確認。Flyway完了後のHibernate検証失敗はEntityと適用スキーマを照合。ddl-autoを変更しない。 |
| 退避失敗 | 対象・所有者・アクセス権、空き容量、ツール版、更新停止、目録と照合結果を確認。不完全な世代は復元に使用せず直近の正常世代を保持。 |
| 復元失敗 | ハッシュ、イメージID、tmpfs容量、DB名・空状態、所有者・ACLを確認。隔離先だけを識別して停止し、新しい検証環境で再試行。既存DBを復元先に切り替えない。 |

## 学習タイマー（F-014、v1.2.0で追加）

ダッシュボードの「学習を開始」または共通ナビから /study-timer を開く。通常のブラウザで http://127.0.0.1:8080 に統一し、資格・方法とモードを選択して開始する。JavaScript、localStorage、Web Locksが必要。ポモドーロは各集中・休憩の後に次の開始を押す。終了後は初回開始日（日本時間）と集中合計を確認し、時間・教材・学習内容を修正して登録する。正の時間は合算後四捨五入して最低1分、上限24時間。登録前は業務DBに保存しない。

- 計測中はスリープ・終了時間も含む。離席時は一時停止する。停止・次開始待ちは加算しない。終了音は画面を開いた状態で開始操作を行い音声再生が許可された場合のみ。背景・終了・スリープ中は遅延や無音の場合がある。
- 保存は同一オリジン・プロファイル内。学習内容も平文で端末に残るため共有端末に注意。登録成功または確認付き破棄で削除。サイトデータ消去・非公開モード終了時は復元できない場合がある。終了中の時計変更と経過時間は完全には区別できない。警告時は時間を確認し、資格削除時は内容を控えて必要なら手動登録する。
- 同一タブの連打と共有タブの競合を抑止し、同一セッション内で処理済みの登録トークンを再使用できない。送信中の再起動や応答喪失では自動再送しない。「登録状況を確認」を押し、判断できなければ一覧で確認する。セッション失効、履歴上限、サーバー停止を跨いだ登録成否は確定できない場合がある。同じ内容の別記録は許可される。処理中や判断できない間は再登録せず、確認後のみ登録済み終了または再入力を選ぶ。
- 開発時は既存Node.js 20で `node --test src/test/js/*.test.mjs` を実行する。npm依存は不要。Java試験と別に実行する。
