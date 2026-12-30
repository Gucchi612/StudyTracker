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
