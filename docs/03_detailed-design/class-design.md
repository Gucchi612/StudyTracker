# クラス設計書

## ENV-00 共通基盤
com.studytracker に起動クラス、config にDB接続検証・Flyway実行とSecurity設定を置く。業務用の controller、service、repository、entity、form、dto は反復ごとに追加。全URLを認証不要とし、標準CSRF保護を維持する。

DatabaseConfigが環境別許可リストと接続順序を管理し、CheckedDataSourceが物理接続を照合する。SecurityConfigでフィルタを定義。entity.CertificationはTBL-001のHibernate検証用に列だけをマッピングし、業務機能と監査処理は反復1に持ち越す。

## 反復1（F-001・F-002基本・F-003基本）
- CertificationController は画面設計第8章のSCR-002〜004と暫定トップを担当。CertificationForm に5項目だけを取り込み、複数値、Bean Validation、実在日・列挙値を検査する。
- CertificationService が登録・取得のトランザクションと表示用 CertificationView への変換を担当。CertificationRepository はJPAで保存・ID順一覧・単件検索を行う。
- Certification はV1のIDENTITY、LearningStatus・ExamResultの文字列列、JPA Auditingによる作成・更新時点を保持する。表示用DTOで予定日と時間を整形する。

## 反復2（F-004・SCR-005）
CertificationController は登録・編集の5項目の取込み、検証、フォーム表示を共通化する。IDはURLだけから取得。CertificationService は保存値を編集用CertificationFormに変換し、更新時は対象を再取得する。Certification は業務5列だけを変更し、ID・監査列を入力対象にしない。

## 反復3（F-006・007）
StudyRecordController が画面入力・遷移を担当。StudyRecordForm は5項目を受け、改行をLFに統一してMI-006〜010を検証。StudyCategory はDB第12章の6種を文字列で保持する。StudyRecordService はJST日付・登録先確認、保存、ページ補正、StudyRecordViewへの変換を担当。StudyRecordRepository は資格を含めてページ取得する。StudyRecord から Certification への単方向ManyToOneとし、所属は更新不可、削除伝播なし。

## 反復4（F-008・009）
StudyRecordController は登録と編集の入力検証・画面を共用し、一覧復帰用の filterId・page を所属から分離する。StudyRecordService は保存済みの所属と編集値を取得し、更新・削除時は StudyRecordRepository で対象をロックして再確認する。StudyRecord は4項目だけ変更可能。StudyRecordDeleteConfirmations はセッションごとに削除確認値と対象ID・更新日時を最大200件保持する。

## 反復5（F-005）
DeleteConfirmations は反復4のセッション管理を共通化し、資格と記録を種別・ID・更新日時で区別する。CertificationController は確認値と遷移を扱い、CertificationService は資格のロック取得、StudyRecordRepository による子の存在確認、削除と外部キー違反の変換を担当する。

## 反復6（F-002・003・010・011）
CertificationService は Clock からJSTの基準日を決め、期間・達成率・試験表示を計算する。StudyRecordRepository は資格別または全体の3合計を StudyTotals（long 分）で返す。詳細用 Detail は既存の資格表示と集計結果をまとめる。一覧は既存の資格照会のみとする。

## 反復7（F-012、F-002・010の経路確定）
CertificationController がトップとSCR-001を担当。CertificationService は既存の Detail 生成処理を共用し、Dashboard（全体の StudyTotals、ID順の Detail 一覧）を返す。StudyRecordRepository は既存SUM式を資格IDでGROUP BYし、明細を読み込まない。

## CR-001（F-013）
CertificationController は CalendarQuery でGET条件を受け、CertificationService が既存 Dashboard と StudyCalendarView をまとめて取得する。StudyCalendarService は条件補正・月間セルと指標の生成を担当。StudyRecordRepository は従来集計と独立した日別集計、詳細取得を担当。

## CR-002

study-timer-coreは時刻を受け取る純粋な遷移、storageは検証と排他、study-timerは画面・音・HTTP。StudyTimerControllerがCertificationService.list、StudyRecordInputValidator（手動と共用）、StudyRecordService.registerを利用。TimerRegistrationsはセッション単位の同期処理。

## CR-003 F-015
表示用の重複番号と画像有無は全資格から一括取得し、画面の絞り込みとは独立させる。画像検証・縮小はService、画像SQLは専用Repository、HTTP入出力はControllerに置く。画像バイナリは通常の資格取得に含めない。

Certificationの読取専用Formulaで同名同日内の順位と画像有無を取得しCertificationViewで表示。CertificationIconServiceはJPEG・PNGを2MiB、各辺4096px、1600万画素まで検査し、縦横比を保ち最大256pxのPNGに再描画する。CertificationServiceからCertificationIconRepositoryを呼び、同じPNGの再設定では更新しない。

## CR-004
LearningMaterialControllerは画面・入力・確認、LearningMaterialServiceは資格固定・排他・教材と画像の同時更新、LearningMaterialRepositoryはJPA永続化。JdbcClientで画像と一覧・集計を取得し通常照会からBYTEAを除外。記録・タイマーは共通の入力検証とStudyRecordServiceを経由する。
