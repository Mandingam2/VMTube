package com.vmtube.app.core.util

import com.atilika.kuromoji.ipadic.Token
import com.atilika.kuromoji.ipadic.Tokenizer
import com.vmtube.app.core.model.LyricLine
import com.vmtube.app.core.model.LyricSyllable
import com.vmtube.app.core.model.SyncedLyrics

/**
 * Offline Japanese Kanji / Hiragana / Katakana -> Hepburn Romaji converter powered by Kuromoji IPADIC,
 * with:
 * - Halfwidth Katakana & fullwidth ASCII/punctuation normalization
 * - Simplified Chinese -> Japanese Kanji normalization for NetEase/Kugou credits & lyrics (`作词`, `编曲`, ...)
 * - Kana & Kanji iteration mark expansion (`々`, `ゝ`, `ゞ`, `ヽ`, `ヾ`)
 * - Multi-stage fallback for unknown (`*`) Kuromoji tokens (stem/okurigana split, single-kanji re-tokenization,
 *   and extensive J-Pop/2010-Jouyou fallback dictionary)
 * - Full-line contextual alignment for syllable-level Romaji (`憎|しみの`, `諦|めて`, `紡|いだ`, `苛|まれ`)
 * - Cross-token / cross-syllable gemination (`っ`/`ッ`), chouonpu (`ー`), `n'` before vowels/y,
 *   and particle handling (`は`->`wa`, `へ`->`e`, `を`->`o`).
 */
object JapaneseRomajiConverter {

    private val tokenizer: Tokenizer by lazy { Tokenizer() }

    private val KANA_DIGRAPHS: Map<String, String> = mapOf(
        "キャ" to "kya", "キュ" to "kyu", "キョ" to "kyo", "キェ" to "kye",
        "シャ" to "sha", "シュ" to "shu", "ショ" to "sho", "シェ" to "she",
        "チャ" to "cha", "チュ" to "chu", "チョ" to "cho", "チェ" to "che",
        "ニャ" to "nya", "ニュ" to "nyu", "ニョ" to "nyo", "ニェ" to "nye",
        "ヒャ" to "hya", "ヒュ" to "hyu", "ヒョ" to "hyo", "ヒェ" to "hye",
        "ミャ" to "mya", "ミュ" to "myu", "ミョ" to "myo", "ミェ" to "mye",
        "リャ" to "rya", "リュ" to "ryu", "リョ" to "ryo", "リェ" to "rye",
        "ギャ" to "gya", "ギュ" to "gyu", "ギョ" to "gyo", "ギェ" to "gye",
        "ジャ" to "ja", "ジュ" to "ju", "ジョ" to "jo", "ジェ" to "je",
        "ヂャ" to "ja", "ヂュ" to "ju", "ヂョ" to "jo",
        "ビャ" to "bya", "ビュ" to "byu", "ビョ" to "byo", "ビェ" to "bye",
        "ピャ" to "pya", "ピュ" to "pyu", "ピョ" to "pyo", "ピェ" to "pye",
        "ファ" to "fa", "フィ" to "fi", "フェ" to "fe", "フォ" to "fo",
        "フャ" to "fya", "フュ" to "fyu", "フョ" to "fyo",
        "ウァ" to "wa", "ウィ" to "wi", "ウゥ" to "wu", "ウェ" to "we", "ウォ" to "wo",
        "ヴァ" to "va", "ヴィ" to "vi", "ヴェ" to "ve", "ヴォ" to "vo",
        "ヴャ" to "vya", "ヴュ" to "vyu", "ヴョ" to "vyo",
        "ティ" to "ti", "トゥ" to "tu", "テャ" to "tya", "テュ" to "tyu", "テョ" to "tyo",
        "ディ" to "di", "ドゥ" to "du", "デャ" to "dya", "デュ" to "dyu", "デョ" to "dyo",
        "ツァ" to "tsa", "ツィ" to "tsi", "ツェ" to "tse", "ツォ" to "tso", "ツュ" to "tsyu",
        "スィ" to "si", "ズィ" to "zi",
        "クァ" to "kwa", "クィ" to "kwi", "クェ" to "kwe", "クォ" to "kwo",
        "グァ" to "gwa", "グィ" to "gwi", "グェ" to "gwe", "グォ" to "gwo",
        "イィ" to "yi", "イェ" to "ye", "ホゥ" to "hu"
    )

    private val KANA_SINGLE: Map<Char, String> = mapOf(
        'ア' to "a", 'イ' to "i", 'ウ' to "u", 'エ' to "e", 'オ' to "o",
        'カ' to "ka", 'キ' to "ki", 'ク' to "ku", 'ケ' to "ke", 'コ' to "ko",
        'サ' to "sa", 'シ' to "shi", 'ス' to "su", 'セ' to "se", 'ソ' to "so",
        'タ' to "ta", 'チ' to "chi", 'ツ' to "tsu", 'テ' to "te", 'ト' to "to",
        'ナ' to "na", 'ニ' to "ni", 'ヌ' to "nu", 'ネ' to "ne", 'ノ' to "no",
        'ハ' to "ha", 'ヒ' to "hi", 'フ' to "fu", 'ヘ' to "he", 'ホ' to "ho",
        'マ' to "ma", 'ミ' to "mi", 'ム' to "mu", 'メ' to "me", 'モ' to "mo",
        'ヤ' to "ya", 'ユ' to "yu", 'ヨ' to "yo",
        'ラ' to "ra", 'リ' to "ri", 'ル' to "ru", 'レ' to "re", 'ロ' to "ro",
        'ワ' to "wa", 'ヰ' to "wi", 'ヱ' to "we", 'ヲ' to "o", 'ン' to "n",
        'ガ' to "ga", 'ギ' to "gi", 'グ' to "gu", 'ゲ' to "ge", 'ゴ' to "go",
        'ザ' to "za", 'ジ' to "ji", 'ズ' to "zu", 'ゼ' to "ze", 'ゾ' to "zo",
        'ダ' to "da", 'ヂ' to "ji", 'ヅ' to "zu", 'デ' to "de", 'ド' to "do",
        'バ' to "ba", 'ビ' to "bi", 'ブ' to "bu", 'ベ' to "be", 'ボ' to "bo",
        'パ' to "pa", 'ピ' to "pi", 'プ' to "pu", 'ペ' to "pe", 'ポ' to "po",
        'ヴ' to "vu", 'ヷ' to "va", 'ヸ' to "vi", 'ヹ' to "ve", 'ヺ' to "vo",
        'ァ' to "a", 'ィ' to "i", 'ゥ' to "u", 'ェ' to "e", 'ォ' to "o",
        'ャ' to "ya", 'ュ' to "yu", 'ョ' to "yo", 'ヮ' to "wa",
        'ヵ' to "ka", 'ヶ' to "ka",
        // Katakana Phonetic Extensions (Ainu/small kana)
        'ㇰ' to "ku", 'ㇱ' to "shi", 'ㇲ' to "su", 'ㇳ' to "to", 'ㇴ' to "nu",
        'ㇵ' to "ha", 'ㇶ' to "hi", 'ㇷ' to "fu", 'ㇸ' to "he", 'ㇹ' to "ho",
        'ㇺ' to "mu", 'ㇻ' to "ra", 'ㇼ' to "ri", 'ㇽ' to "ru", 'ㇾ' to "re", 'ㇿ' to "ro"
    )

    private val HALFWIDTH_KANA_BASE: Map<Char, Char> = mapOf(
        'ｦ' to 'ヲ', 'ｧ' to 'ァ', 'ｨ' to 'ィ', 'ｩ' to 'ゥ', 'ｪ' to 'ェ', 'ｫ' to 'ォ',
        'ｬ' to 'ャ', 'ｭ' to 'ュ', 'ｮ' to 'ョ', 'ｯ' to 'ッ', 'ｰ' to 'ー',
        'ｱ' to 'ア', 'ｲ' to 'イ', 'ｳ' to 'ウ', 'ｴ' to 'エ', 'ｵ' to 'オ',
        'ｶ' to 'カ', 'ｷ' to 'キ', 'ｸ' to 'ク', 'ｹ' to 'ケ', 'ｺ' to 'コ',
        'ｻ' to 'サ', 'ｼ' to 'シ', 'ｽ' to 'ス', 'ｾ' to 'セ', 'ｿ' to 'ソ',
        'ﾀ' to 'タ', 'ﾁ' to 'チ', 'ﾂ' to 'ツ', 'ﾃ' to 'テ', 'ﾄ' to 'ト',
        'ﾅ' to 'ナ', 'ﾆ' to 'ニ', 'ﾇ' to 'ヌ', 'ﾈ' to 'ネ', 'ﾉ' to 'ノ',
        'ﾊ' to 'ハ', 'ﾋ' to 'ヒ', 'ﾌ' to 'フ', 'ﾍ' to 'ヘ', 'ﾎ' to 'ホ',
        'ﾏ' to 'マ', 'ﾐ' to 'ミ', 'ﾑ' to 'ム', 'ﾒ' to 'メ', 'ﾓ' to 'モ',
        'ﾔ' to 'ヤ', 'ﾕ' to 'ユ', 'ﾖ' to 'ヨ',
        'ﾗ' to 'ラ', 'ﾘ' to 'リ', 'ﾙ' to 'ル', 'ﾚ' to 'レ', 'ﾛ' to 'ロ',
        'ﾜ' to 'ワ', 'ﾝ' to 'ン'
    )

    private val DAKUTEN_MAP: Map<Char, Char> = mapOf(
        'ウ' to 'ヴ',
        'カ' to 'ガ', 'キ' to 'ギ', 'ク' to 'グ', 'ケ' to 'ゲ', 'コ' to 'ゴ',
        'サ' to 'ザ', 'シ' to 'ジ', 'ス' to 'ズ', 'セ' to 'ゼ', 'ソ' to 'ゾ',
        'タ' to 'ダ', 'チ' to 'ヂ', 'ツ' to 'ヅ', 'テ' to 'デ', 'ト' to 'ド',
        'ハ' to 'バ', 'ヒ' to 'ビ', 'フ' to 'ブ', 'ヘ' to 'ベ', 'ホ' to 'ボ'
    )

    private val HANDAKUTEN_MAP: Map<Char, Char> = mapOf(
        'ハ' to 'パ', 'ヒ' to 'ピ', 'フ' to 'プ', 'ヘ' to 'ペ', 'ホ' to 'ポ'
    )

    /**
     * Strictly Simplified Chinese characters commonly appearing in NetEase/Kugou metadata
     * (`作词`, `编曲`, `制作`, `录音`, `监制`, ...) and user-uploaded Japanese lyrics,
     * mapped to their Japanese Shinjitai/Kyujitai counterparts so Kuromoji reads them naturally.
     */
    private val SIMPLIFIED_TO_JP_KANJI: Map<Char, Char> = mapOf(
        '词' to '詞', '编' to '編', '录' to '録', '监' to '監', '乐' to '楽', '声' to '声',
        '爱' to '愛', '梦' to '夢', '风' to '風', '云' to '雲', '泪' to '涙', '叶' to '葉',
        '鸟' to '鳥', '龙' to '龍', '剑' to '剣', '战' to '戦', '灭' to '滅', '绝' to '絶',
        '愿' to '願', '无' to '無', '归' to '帰', '开' to '開', '关' to '関', '门' to '門',
        '间' to '間', '时' to '時', '钟' to '鐘', '镜' to '鏡', '红' to '紅', '蓝' to '藍',
        '绿' to '緑', '银' to '銀', '铁' to '鉄', '钢' to '鋼', '线' to '線', '丝' to '糸',
        '纸' to '紙', '书' to '書', '语' to '語', '话' to '話', '说' to '説', '听' to '聴',
        '见' to '見', '观' to '観', '觉' to '覚', '记' to '記', '忆' to '憶', '遗' to '遺',
        '欢' to '歓', '伤' to '傷', '叹' to '嘆', '惊' to '驚', '恶' to '悪', '运' to '運',
        '缘' to '縁', '离' to '離', '拥' to '擁', '弃' to '棄', '选' to '選', '择' to '択',
        '决' to '決', '变' to '変', '动' to '動', '飞' to '飛', '跃' to '躍', '坠' to '墜',
        '碎' to '砕', '坏' to '壊', '灵' to '霊', '圣' to '聖', '仆' to '僕', '敌' to '敵',
        '亲' to '親', '孙' to '孫', '儿' to '児', '妇' to '婦', '岁' to '歳', '乡' to '郷',
        '镇' to '鎮', '桥' to '橋', '车' to '車', '机' to '機', '齿' to '歯', '颊' to '頬',
        '颈' to '頸', '发' to '発', '肤' to '膚', '脑' to '脳', '脏' to '臓', '脉' to '脈',
        '气' to '気', '响' to '響', '鸣' to '鳴', '调' to '調', '韵' to '韻', '节' to '節',
        '剧' to '劇', '戏' to '戯', '图' to '図', '视' to '視', '频' to '頻', '网' to '網',
        '页' to '頁', '标' to '標', '辑' to '輯', '专' to '専', '单' to '単', '对' to '対',
        '错' to '錯', '虽' to '雖', '为' to '為', '经' to '経', '应' to '応', '该' to '該',
        '须' to '須', '请' to '請', '让' to '譲', '给' to '給', '从' to '従', '过' to '過',
        '这' to '這', '谁' to '誰', '几' to '幾', '亿' to '億', '两' to '両', '个' to '個',
        '张' to '張', '种' to '種', '类' to '類', '样' to '様', '块' to '塊', '颗' to '顆',
        '阵' to '陣', '场' to '場', '头' to '頭', '顶' to '頂', '势' to '勢', '态' to '態',
        '质' to '質', '价' to '価', '费' to '費', '钱' to '銭', '币' to '幣', '铜' to '銅',
        '铃' to '鈴', '锁' to '鎖', '锋' to '鋒', '锐' to '鋭', '长' to '長', '问' to '問',
        '闻' to '聞', '闹' to '鬧', '闪' to '閃', '闭' to '閉', '闲' to '閑', '闷' to '悶',
        '阅' to '閲', '阔' to '闊', '阳' to '陽', '阴' to '陰', '际' to '際', '陆' to '陸',
        '陈' to '陳', '险' to '険', '隐' to '隠', '难' to '難', '电' to '電', '雾' to '霧',
        '顺' to '順', '顽' to '頑', '顾' to '顧', '顿' to '頓', '领' to '領', '题' to '題',
        '颜' to '顔', '额' to '額', '颠' to '顛', '颤' to '顫', '飘' to '飄', '饰' to '飾',
        '饭' to '飯', '饮' to '飲', '饱' to '飽', '饿' to '餓', '馆' to '館', '马' to '馬',
        '驰' to '馳', '驱' to '駆', '驻' to '駐', '驾' to '駕', '骂' to '罵', '骄' to '驕',
        '验' to '験', '骏' to '駿', '骑' to '騎', '骗' to '騙', '骚' to '騒', '骤' to '驟',
        '鱼' to '魚', '鲜' to '鮮', '鸦' to '鴉', '鸭' to '鴨', '鸿' to '鴻', '鹤' to '鶴',
        '鹰' to '鷹', '齐' to '斉', '龄' to '齢', '龟' to '亀', '贝' to '貝', '负' to '負',
        '贡' to '貢', '财' to '財', '责' to '責', '贤' to '賢', '败' to '敗', '货' to '貨',
        '贪' to '貪', '贫' to '貧', '购' to '購', '贯' to '貫', '贱' to '賤', '贴' to '貼',
        '贵' to '貴', '贷' to '貸', '贸' to '貿', '贺' to '賀', '贼' to '賊', '资' to '資',
        '赏' to '賞', '赐' to '賜', '赔' to '賠', '赖' to '頼', '赛' to '賽', '赞' to '賛',
        '赠' to '贈', '赢' to '贏', '轨' to '軌', '转' to '転', '轮' to '輪', '软' to '軟',
        '轰' to '轟', '轻' to '軽', '载' to '載', '较' to '較', '辅' to '輔', '辆' to '両',
        '辈' to '輩', '辉' to '輝', '输' to '輸', '达' to '達', '迁' to '遷', '迈' to '邁',
        '还' to '還', '进' to '進', '远' to '遠', '违' to '違', '连' to '連', '迟' to '遅',
        '迹' to '跡', '逊' to '遜', '递' to '逓', '邻' to '隣', '酿' to '醸', '释' to '釈',
        '针' to '針', '钉' to '釘', '钓' to '釣', '钥' to '鑰', '铭' to '銘', '锦' to '錦',
        '键' to '鍵', '锯' to '鋸', '鉴' to '鑑', '缠' to '纏', '纤' to '繊', '约' to '約',
        '级' to '級', '纪' to '紀', '纯' to '純', '纱' to '紗', '纲' to '綱', '纳' to '納',
        '纵' to '縦', '纷' to '紛', '纹' to '紋', '纺' to '紡', '纽' to '紐', '练' to '練',
        '组' to '組', '细' to '細', '织' to '織', '终' to '終', '绊' to '絆', '结' to '結',
        '绕' to '繞', '绘' to '絵', '络' to '絡', '统' to '統', '继' to '継', '绩' to '績',
        '绪' to '緒', '续' to '続', '绮' to '綺', '绯' to '緋', '绳' to '縄', '维' to '維',
        '绵' to '綿', '综' to '綜', '缀' to '綴', '缓' to '緩', '纬' to '緯', '缚' to '縛',
        '缝' to '縫', '缩' to '縮', '艺' to '芸', '苍' to '蒼', '苏' to '蘇', '劳' to '労',
        '荣' to '栄', '药' to '薬', '获' to '獲', '荡' to '蕩', '萧' to '蕭', '萨' to '薩',
        '藏' to '蔵', '兰' to '蘭', '规' to '規', '觅' to '覓', '览' to '覧', '计' to '計',
        '订' to '訂', '认' to '認', '讨' to '討', '训' to '訓', '议' to '議', '讯' to '訊',
        '讲' to '講', '许' to '許', '论' to '論', '讽' to '諷', '设' to '設', '访' to '訪',
        '证' to '証', '评' to '評', '识' to '識', '诈' to '詐', '诉' to '訴', '诊' to '診',
        '诏' to '詔', '译' to '訳', '试' to '試', '诗' to '詩', '诚' to '誠', '诞' to '誕',
        '诡' to '詭', '询' to '詢', '详' to '詳', '误' to '誤', '诵' to '誦', '诸' to '諸',
        '诺' to '諾', '读' to '読', '课' to '課', '谅' to '諒', '谈' to '談', '谋' to '謀',
        '谎' to '嘘', '谐' to '諧', '谓' to '謂', '谜' to '謎', '谢' to '謝', '谣' to '謡',
        '谨' to '謹', '谱' to '譜', '谴' to '譴', '护' to '護', '写' to '写', '实' to '実',
        '宝' to '宝', '审' to '審', '宠' to '寵', '宽' to '寛', '导' to '導', '寻' to '尋',
        '寿' to '寿', '层' to '層', '属' to '属', '岛' to '島', '峡' to '峡', '岚' to '嵐',
        '崭' to '嶄', '师' to '師', '带' to '帯', '广' to '広', '庄' to '荘', '庆' to '慶',
        '废' to '廃', '异' to '異', '弹' to '弾', '当' to '当', '彻' to '徹', '径' to '径',
        '忧' to '憂', '怀' to '懐', '怜' to '憐', '总' to '総', '恳' to '懇', '恼' to '悩',
        '悬' to '懸', '惧' to '惧', '惨' to '惨', '惩' to '懲', '愤' to '憤', '执' to '執',
        '扩' to '拡', '扫' to '掃', '扬' to '揚', '扰' to '擾', '抚' to '撫', '报' to '報',
        '担' to '担', '拟' to '擬', '拨' to '撥', '挡' to '擋', '挥' to '揮', '损' to '損',
        '换' to '換', '据' to '拠', '掷' to '擲', '摆' to '擺', '摇' to '揺', '摘' to '摘',
        '数' to '数', '断' to '断', '旷' to '曠', '昼' to '昼', '显' to '顕', '晓' to '暁',
        '暂' to '暫', '术' to '術', '杀' to '殺', '杂' to '雑', '权' to '権', '极' to '極',
        '构' to '構', '枪' to '槍', '枫' to '楓', '栈' to '桟', '栋' to '棟', '栏' to '欄',
        '树' to '樹', '检' to '検', '楼' to '楼', '樱' to '桜', '欧' to '欧', '残' to '残',
        '汇' to '彙', '汉' to '漢', '污' to '汚', '汤' to '湯', '沟' to '溝', '沧' to '滄',
        '浅' to '浅', '泽' to '沢', '洁' to '潔', '洒' to '洒', '浊' to '濁', '测' to '測',
        '济' to '済', '浓' to '濃', '涂' to '塗', '涛' to '涛', '涟' to '漣', '涤' to '滌',
        '润' to '潤', '涨' to '漲', '涩' to '渋', '渐' to '漸', '渔' to '漁', '渗' to '滲',
        '湾' to '湾', '湿' to '湿', '溃' to '潰', '溅' to '濺', '滞' to '滞', '满' to '満',
        '滤' to '濾', '滥' to '濫', '滨' to '浜', '滩' to '灘', '灯' to '灯', '灾' to '災',
        '灿' to '燦', '炉' to '炉', '炼' to '煉', '烂' to '爛', '烛' to '燭', '烟' to '煙',
        '烦' to '煩', '烧' to '焼', '热' to '熱', '焕' to '煥', '爷' to '爺', '牵' to '牽',
        '牺' to '犠', '犹' to '猶', '独' to '独', '狭' to '狭', '猎' to '猟', '献' to '献',
        '环' to '環', '现' to '現', '琐' to '瑣', '畅' to '暢', '疗' to '療', '疯' to '瘋',
        '瘫' to '癱', '皱' to '皺', '盘' to '盤', '盖' to '蓋', '盗' to '盗', '众' to '衆',
        '瞩' to '嘱', '矫' to '矯', '矿' to '鉱', '码' to '碼', '砖' to '磚', '硕' to '碩',
        '确' to '確', '碍' to '碍', '礼' to '礼', '祷' to '禱', '祸' to '禍', '积' to '積',
        '称' to '称', '秽' to '穢', '稳' to '穏', '穷' to '窮', '窃' to '窃', '窍' to '竅',
        '窑' to '窯', '窜' to '竄', '窥' to '窺', '竞' to '競', '笔' to '筆', '筑' to '築',
        '筛' to '篩', '筝' to '筝', '签' to '簽', '简' to '簡', '粮' to '糧', '紧' to '緊',
        '纠' to '糾', '罗' to '羅', '罚' to '罰', '罢' to '罷', '翘' to '翹', '耸' to '聳',
        '耻' to '恥', '联' to '連', '聪' to '聡', '肃' to '粛', '肠' to '腸', '肿' to '腫',
        '胀' to '脹', '胁' to '脅', '胆' to '胆', '胜' to '勝', '胶' to '膠', '脐' to '臍',
        '脸' to '臉', '腊' to '臘', '腻' to '膩', '腾' to '騰', '舰' to '艦', '舱' to '艙',
        '艰' to '艱', '艳' to '艶', '芦' to '芦', '茎' to '茎', '茧' to '繭', '荐' to '薦',
        '荤' to '葷', '荧' to '蛍', '莲' to '蓮', '营' to '営', '葱' to '葱', '蒋' to '蒋',
        '蓄' to '蓄', '蕴' to '蘊', '虑' to '慮', '虚' to '虚', '虫' to '虫', '蚀' to '蝕',
        '蚕' to '蚕', '蛮' to '蛮', '蛰' to '蟄', '蜕' to '蛻', '蜗' to '蝸', '蝇' to '蠅',
        '蝉' to '蝉', '补' to '補', '衬' to '襯', '袭' to '襲', '装' to '装', '裤' to '袴',
        '复' to '複', '触' to '触', '词' to '詞', '编' to '編', '监' to '監', '制' to '製',
        '筹' to '籌', '带' to '帯', '贝' to '貝', '统' to '統'
    ).filter { (k, v) -> k != v }

    /**
     * Known lyrics compounds / verb stems that Kuromoji IPADIC 2.7.0 either misses (`*`)
     * or misreads when split across syllables.
     */
    private val FALLBACK_COMPOUND_KANA: Map<String, String> = mapOf(
        "苛まれ" to "サイナマレ", "苛む" to "サイナム", "苛ま" to "サイナマ", "苛め" to "イジメ",
        "諦めて" to "アキラメテ", "諦める" to "アキラメル", "諦め" to "アキラメ",
        "紡いだ" to "ツムイダ", "紡いで" to "ツムイデ", "紡ぐ" to "ツムグ", "紡ぎ" to "ツムギ",
        "罵倒" to "バトウ", "廻廻" to "カイカイ", "奇譚" to "キタン", "廻る" to "メグル", "廻り" to "メグリ",
        "辿り" to "タドリ", "辿る" to "タドル", "辿っ" to "タドッ",
        "繋い" to "ツナイ", "繋ぐ" to "ツナグ", "繋げ" to "ツナゲ", "繋が" to "ツナガ",
        "儚い" to "ハカナイ", "儚く" to "ハカナク", "儚さ" to "ハカナサ",
        "綻び" to "ホコロビ", "綻ぶ" to "ホコロブ", "綻ん" to "ホコロン",
        "軋む" to "キシム", "軋み" to "キシミ", "軋ん" to "キシン",
        "滲む" to "ニジム", "滲み" to "ニジミ", "滲ん" to "ニジン",
        "歪む" to "ユガム", "歪み" to "ユガミ", "歪ん" to "ユガン", "歪な" to "イビツナ",
        "脆い" to "モロイ", "脆く" to "モロク", "脆さ" to "モロサ",
        "煌めく" to "キラメク", "煌めき" to "キラメキ", "煌めい" to "キラメイ",
        "眩しい" to "マブシイ", "眩しく" to "マブシク", "眩暈" to "メマイ",
        "囁く" to "ササヤク", "囁き" to "ササヤキ", "囁い" to "ササヤイ",
        "嘲笑" to "チョウショウ", "躊躇" to "チュウチョ", "彷徨" to "サマヨ",
        "怯え" to "オビエ", "咽ぶ" to "ムセブ", "咽び" to "ムセビ",
        "喧嘩" to "ケンカ", "曖昧" to "アイマイ", "綺麗" to "キレイ", "挨拶" to "アイサツ",
        "薔薇" to "バラ", "憂鬱" to "ユウウツ", "刹那" to "セツナ", "螺旋" to "ラセン",
        "煉獄" to "レンゴク", "黎明" to "レイメイ", "慟哭" to "ドウコク", "邂逅" to "カイコウ",
        "傀儡" to "クグツ", "泡沫" to "ウタカタ", "朧気" to "オボロゲ", "嗚咽" to "オエツ",
        "嫉妬" to "シット", "葛藤" to "カットウ", "焦燥" to "ショウソウ", "慟哭" to "ドウコク",
        "灼熱" to "シャクネツ", "刹那" to "セツナ", "儚" to "ハカナ", "蒼穹" to "ソウキュウ",
        "燐寸" to "マッチ", "硝子" to "ガラス", "珈琲" to "コーヒー", "煙草" to "タバコ",
        "檸檬" to "レモン", "林檎" to "リンゴ", "葡萄" to "ブドウ", "苺" to "イチゴ",
        "紫陽花" to "アジサイ", "向日葵" to "ヒマワリ", "彼岸花" to "ヒガンバナ",
        "天の川" to "アマノガワ", "陽炎" to "カゲロウ", "五月雨" to "サミダレ",
        "時雨" to "シグレ", "夕立" to "ユウダチ", "吹雪" to "フブキ", "雪崩" to "ナダレ",
        "足音" to "アシオト", "息吹" to "イブキ", "行方" to "ユクエ", "名残" to "ナゴリ",
        "一人" to "ヒトリ", "二人" to "フタリ", "大人" to "オトナ", "今日" to "キョウ",
        "明日" to "アシタ", "昨日" to "キノウ", "今年" to "コトシ", "今夜" to "コンヤ",
        "笑顔" to "エガオ", "素顔" to "スガオ", "横顔" to "ヨコガオ", "寝顔" to "ネガオ",
        "作词" to "サクシ", "作詞" to "サクシ", "作曲" to "サッキョク",
        "编曲" to "ヘンキョク", "編曲" to "ヘンキョク", "制作" to "セイサク",
        "混音" to "コンオン", "録音" to "ロクオン", "和声" to "ワセイ",
        "吉他" to "ギター", "貝斯" to "ベース", "隙間" to "スキマ",
        "秘密" to "ヒミツ", "微笑" to "ホホエ"
    )

    /**
     * Fallback single-kanji Katakana readings for 2010 Jouyou additions, Jinmeiyou,
     * and common J-Pop / anime / rock / Vocaloid lyrics kanji that Kuromoji IPADIC 2.7.0
     * leaves as `"*"` when encountered in isolation or unknown compounds.
     */
    private val FALLBACK_KANJI_KANA: Map<Char, String> = mapOf(
        // Bokurano & common Eve/J-Pop kanji
        '諦' to "アキラ", '苛' to "サイナ", '罵' to "バ", '紡' to "ツム", '憎' to "ニク",
        '燥' to "ソウ", '虚' to "ムナ", '寂' to "サビ", '繊' to "セン", '欠' to "カ",
        '魂' to "タマシイ", '叫' to "サケ", '燃' to "モ", '救' to "スク", '許' to "ユル",
        '馳' to "ハセ", '駆' to "カケ", '償' to "ツグナ", '傷' to "キズ", '悔' to "クイ",
        // 2010 Jouyou additions & frequent lyrics kanji missing from IPADIC 2.7.0
        '廻' to "メグ", '辿' to "タド", '繋' to "ツナ", '儚' to "ハカナ", '綻' to "ホコロ",
        '軋' to "キシ", '滲' to "ニジ", '歪' to "ユガ", '脆' to "モロ", '煌' to "キラ",
        '眩' to "マブ", '慟' to "ドウ", '哭' to "コク", '蝕' to "ムシバ", '檻' to "オリ",
        '棘' to "トゲ", '喉' to "ノド", '頬' to "ホオ", '瞳' to "ヒトミ", '唇' to "クチビル",
        '膝' to "ヒザ", '肘' to "ヒジ", '爪' to "ツメ", '鍵' to "カギ", '罠' to "ワナ",
        '嘘' to "ウソ", '噂' to "ウワサ", '喧' to "ケン", '嘩' to "カ", '曖' to "アイ",
        '昧' to "マイ", '鬱' to "ウツ", '憂' to "ウ", '羞' to "ハジ", '怯' to "オビ",
        '躊' to "チュウ", '躇' to "チョ", '彷' to "ホウ", '徨' to "コウ", '囁' to "ササヤ",
        '嘲' to "アザケ", '咽' to "ムセ", '涙' to "ナミダ", '雫' to "シズク", '霞' to "カスミ",
        '霧' to "キリ", '嵐' to "アラシ", '虹' to "ニジ", '雷' to "カミナリ", '稲' to "イナ",
        '焔' to "ホノオ", '炎' to "ホノオ", '熾' to "オキ", '灰' to "ハイ", '塵' to "チリ",
        '埃' to "ホコリ", '闇' to "ヤミ", '影' to "カゲ", '黎' to "レイ", '曙' to "アケボノ",
        '暁' to "アカツキ", '宵' to "ヨイ", '朧' to "オボロ", '儚' to "ハカナ", '刹' to "セツ",
        '那' to "ナ", '煉' to "レン", '獄' to "ゴク", '螺' to "ラ", '旋' to "セン",
        '邂' to "カイ", '逅' to "コウ", '傀' to "カイ", '儡' to "ライ", '沫' to "マツ",
        '泡' to "アワ", '薔' to "バ", '薇' to "ラ", '桜' to "サクラ", '蕾' to "ツボミ",
        '蓮' to "ハス", '葵' to "アオイ", '楓' to "カエデ", '椿' to "ツバキ", '菫' to "スミレ",
        '藍' to "アイ", '蒼' to "アオ", '碧' to "アオ", '紅' to "クレナイ", '緋' to "ヒ",
        '朱' to "シュ", '翠' to "ミドリ", '琥' to "コ", '珀' to "ハク", '瑠' to "ル",
        '璃' to "リ", '耀' to "カガヤ", '輝' to "カガヤ", '閃' to "ヒラメ", '燐' to "リン",
        '冴' to "サエ", '凍' to "コオ", '溶' to "ト", '砕' to "クダ", '裂' to "サ",
        '貫' to "ツラヌ", '刺' to "サ", '斬' to "キ", '薙' to "ナギ", '堕' to "オ",
        '墜' to "ツイ", '沈' to "シズ", '溺' to "オボ", '漂' to "タダヨ", '揺' to "ユ",
        '震' to "フル", '慄' to "リツ", '悶' to "モダ", '喘' to "アエ", '喘' to "アエ",
        '嘆' to "ナゲ", '慟' to "ドウ", '嗚' to "オ", '泣' to "ナ", '咆' to "ホウ",
        '哮' to "コウ", '吼' to "ホ", '嘶' to "イナナ", '唄' to "ウタ", '詠' to "ヨ",
        '謳' to "ウタ", '讃' to "サン", '祈' to "イノ", '誓' to "チカ", '呪' to "ノロ",
        '祟' to "タタリ", '憑' to "ツ", '魅' to "ミ", '惑' to "マド", '誘' to "サソ",
        '騙' to "ダマ", '欺' to "アザム", '裏' to "ウラ", '叛' to "ハン", '贖' to "アガナ",
        '赦' to "ユル", '癒' to "イヤ", '慈' to "イツク", '憐' to "アワレ", '慕' to "シタ",
        '憧' to "アコガ", '恋' to "コイ", '愛' to "アイ", '絆' to "キズナ", '契' to "チギ",
        '逢' to "ア", '巡' to "メグ", '遡' to "サカノボ", '超' to "コ", '越' to "コ",
        '翔' to "カケ", '飛' to "ト", '跳' to "ハ", '踊' to "オド", '舞' to "マ",
        '描' to "エガ", '彩' to "イロド", '染' to "ソ", '飾' to "カザ", '纏' to "マト",
        '剥' to "ハ", '脱' to "ヌ", '隠' to "カク", '潜' to "ヒソ", '窺' to "ウカガ",
        '覗' to "ノゾ", '睨' to "ニラ", '眺' to "ナガ", '見' to "ミ", '閉' to "ト",
        '塞' to "フサ", '繋' to "ツナ", '解' to "ト", '縛' to "シバ", '掴' to "ツカ",
        '握' to "ニギ", '撫' to "ナ", '擦' to "コス", '拭' to "ヌグ", '掬' to "スク",
        '零' to "コボ", '溢' to "アフ", '満' to "ミ", '渇' to "カワ", '枯' to "カ",
        '朽' to "ク", '腐' to "クサ", '錆' to "サビ", '褪' to "ア", '霞' to "カス",
        '淀' to "ヨド", '濁' to "ニゴ", '澄' to "ス", '透' to "ス", '映' to "ウツ",
        '照' to "テ", '翳' to "カゲ", '陰' to "カゲ", '陽' to "ヒ", '日' to "ヒ",
        '月' to "ツキ", '星' to "ホシ", '宙' to "ソラ", '空' to "ソラ", '穹' to "キュウ",
        '雲' to "クモ", '風' to "カゼ", '雨' to "アメ", '雪' to "ユキ", '氷' to "コオリ",
        '海' to "ウミ", '波' to "ナミ", '潮' to "シオ", '渚' to "ナギサ", '汀' to "ミギワ",
        '森' to "モリ", '林' to "ハヤシ", '樹' to "キ", '枝' to "エダ", '葉' to "ハ",
        '花' to "ハナ", '華' to "ハナ", '咲' to "サ", '散' to "チ", '舞' to "マ",
        '蝶' to "チョウ", '蛍' to "ホタル", '鳥' to "トリ", '翼' to "ツバサ", '羽' to "ハネ",
        '鴉' to "カラス", '梟' to "フクロウ", '狼' to "オオカミ", '狐' to "キツネ", '猫' to "ネコ",
        '龍' to "リュウ", '竜' to "リュウ", '鬼' to "オニ", '妖' to "アヤカシ", '魔' to "マ",
        '神' to "カミ", '仏' to "ホトケ", '聖' to "セイ", '罪' to "ツミ", '罰' to "バツ",
        '業' to "ゴウ", '咎' to "トガ", '枷' to "カセ", '鎖' to "クサリ", '刃' to "ヤイバ",
        '剣' to "ツルギ", '刀' to "カタナ", '槍' to "ヤリ", '盾' to "タテ", '鎧' to "ヨロイ",
        '兜' to "カブト", '弓' to "ユミ", '矢' to "ヤ", '銃' to "ジュウ", '弾' to "タマ",
        '血' to "チ", '骨' to "ホネ", '肉' to "ニク", '肌' to "ハダ", '胸' to "ムネ",
        '脈' to "ミャク", '鼓' to "コ", '息' to "イキ", '声' to "コエ", '音' to "オト",
        '響' to "ヒビ", '鳴' to "ナ", '鐘' to "カネ", '鈴' to "スズ", '弦' to "ゲン",
        '琴' to "コト", '笛' to "フエ", '歌' to "ウタ", '詩' to "ウタ", '詞' to "シ",
        '曲' to "キョク", '譜' to "フ", '律' to "リツ", '韻' to "イン", '節' to "フシ",
        '夢' to "ユメ", '幻' to "マボロシ", '現' to "ウツツ", '嘘' to "ウソ", '真' to "マコト",
        '偽' to "イツワ", '仮' to "カリ", '面' to "メン", '鏡' to "カガミ", '硝' to "ショウ",
        '扉' to "トビラ", '窓' to "マド", '壁' to "カベ", '柵' to "サク", '塔' to "トウ",
        '城' to "シロ", '宮' to "ミヤ", '殿' to "デン", '廟' to "ビョウ", '墓' to "ハカ",
        '棺' to "ヒツギ", '骸' to "ムクロ", '屍' to "シカバネ", '亡' to "ナ", '霊' to "レイ",
        '魄' to "ハク", '冥' to "メイ", '幽' to "ユウ", '玄' to "ゲン", '蒼' to "ソウ",
        '逢' to "ア", '誰' to "ダレ", '僕' to "ボク", '俺' to "オレ", '君' to "キミ",
        '貴' to "キ", '汝' to "ナンジ", '己' to "オノレ", '彼' to "カレ", '此' to "コ",
        '其' to "ソ", '何' to "ナニ", '幾' to "イク", '皆' to "ミナ", '全' to "ゼン",
        '独' to "ヒト", '孤' to "コ", '唯' to "タダ", '只' to "タダ", '尚' to "ナオ",
        '未' to "マダ", '既' to "スデ", '曾' to "カツ", '嘗' to "カツ", '忽' to "タチマ",
        '刹' to "セツ", '暫' to "シバ", '永' to "エイ", '久' to "キュウ", '悠' to "ユウ",
        '遥' to "ハルカ", '彼' to "カ", '此' to "コ", '傍' to "ソバ", '隣' to "トナリ",
        '奥' to "オク", '底' to "ソコ", '果' to "ハテ", '端' to "ハシ", '狭' to "ハザマ",
        '凄' to "スゴ", '酷' to "ヒド", '醜' to "ミニク", '美' to "ウツク", '麗' to "ウツク",
        '艶' to "アデ", '妖' to "アヤ", '怪' to "アヤ", '奇' to "キ", '譚' to "タン",
        '謎' to "ナゾ", '秘' to "ヒ", '密' to "ミツ",
        '羨' to "ウラヤ", '妬' to "ネタ", '嫉' to "シツ", '恨' to "ウラ", '怨' to "エン",
        '憤' to "イキドオ", '怒' to "イカ", '呆' to "アキ", '驚' to "オドロ", '怖' to "コワ",
        '恐' to "オソ", '畏' to "オソ", '憧' to "アコガ", '焦' to "アセ", '慌' to "アワ",
        '迷' to "マヨ", '惑' to "マド", '戸' to "ト", '躓' to "ツマズ", '転' to "コロ",
        '滑' to "スベ", '這' to "ハ", '蹲' to "ウズクマ", '跪' to "ヒザマズ", '佇' to "タタズ",
        '彷' to "サマヨ", '憑' to "ツ", '噛' to "カ", '齧' to "カジ", '呑' to "ノ",
        '嚥' to "エン", '吐' to "ハ", '嘔' to "オウ", '咳' to "セキ", '喚' to "ワメ",
        '罵' to "ノノシ", '貶' to "ケナ", '蔑' to "サゲス", '嘲' to "アザワラ", '嗤' to "ワラ",
        '笑' to "ワラ", '微' to "ビ",
        '睨' to "ニラ", '眩' to "マブ", '暈' to "メマイ", '翳' to "カザ", '靡' to "ナビ",
        '揺' to "ユ", '煌' to "キラ", '燦' to "サン", '爛' to "ラン", '漫' to "マン",
        '醒' to "サ", '覚' to "サ", '眠' to "ネム", '睡' to "スイ", '微' to "カスカ",
        '朦' to "モウ", '朧' to "オボロ", '曖' to "アイ", '昧' to "マイ", '茫' to "ボウ",
        '漠' to "バク", '穹' to "キュウ", '碧' to "ヘキ", '翠' to "スイ", '茜' to "アカネ",
        '紫' to "ムラサキ", '紺' to "コン", '藍' to "アイ", '漆' to "ウルシ", '墨' to "スミ",
        '銀' to "ギン", '金' to "キン", '白' to "シロ", '黒' to "クロ", '灰' to "ハイ",
        '虹' to "ニジ", '霞' to "カスミ", '霰' to "アラレ", '雹' to "ヒョウ", '霜' to "シモ",
        '露' to "ツユ", '雫' to "シズク", '澪' to "ミオ", '漣' to "サザナミ", '涛' to "ナミ",
        '渦' to "ウズ", '淵' to "フチ", '潭' to "タン", '滝' to "タキ", '渓' to "タニ",
        '峡' to "キョウ", '嶺' to "ミネ", '峰' to "ミネ", '崖' to "ガケ", '麓' to "フモト",
        '峠' to "トウゲ", '轍' to "ワダチ", '軌' to "キ", '跡' to "アト", '痕' to "アト",
        '絆' to "キズナ", '紡' to "ツム", '織' to "オ", '縫' to "ヌ", '綴' to "ツヅ",
        '纏' to "マト", '綻' to "ホコロ", '解' to "ホド", '結' to "ムス", '繋' to "ツナ",
        '絡' to "カラ", '縛' to "シバ", '毀' to "コワ", '壊' to "コワ", '崩' to "クズ",
        '堕' to "ダ", '滅' to "ホロ", '燼' to "ジン", '熾' to "シ", '燻' to "クユ",
        '灼' to "シャク", '焙' to "ホウ", '焦' to "コ", '燼' to "モエカス", '焔' to "ホノオ",
        '燈' to "トモシビ", '灯' to "アカリ", '燭' to "ショク", '蛍' to "ホタル", '燐' to "リン",
        '閃' to "セン", '瞬' to "マバタ", '刹' to "セツ", '昏' to "クラ", '冥' to "クラ",
        '晦' to "カイ", '曖' to "アイ", '曙' to "アケボノ", '旦' to "タン", '旭' to "アサヒ",
        '昇' to "ノボ", '沈' to "シズ", '暮' to "ク", '宵' to "ヨイ", '更' to "フ",
        '甦' to "ヨミガエ", '蘇' to "ヨミガエ", '還' to "カエ", '廻' to "メグ", '辿' to "タド",
        '辿' to "タド", '邁' to "マイ", '遜' to "ソン", '遼' to "リョウ", '遥' to "ハルカ",
        '佇' to "タタズ", '俯' to "ウツム", '仰' to "アオ", '窺' to "ウカガ", '囁' to "ササヤ",
        '呟' to "ツブヤ", '喘' to "アエ", '咽' to "ムセ", '啜' to "スス", '噛' to "カ",
        '喚' to "ワメ", '嘆' to "ナゲ", '慟' to "ドウ", '哭' to "コク", '哮' to "コウ",
        '咆' to "ホウ", '喧' to "ケン", '嘩' to "カ", '罵' to "バ", '嘲' to "チョウ",
        '嗤' to "シ", '蔑' to "ベツ", '貶' to "ヘン", '欺' to "ギ", '騙' to "ダマ",
        '罠' to "ワナ", '檻' to "オリ", '枷' to "カセ", '鎖' to "クサリ", '鍵' to "カギ",
        '扉' to "トビラ", '隙' to "スキ", '棘' to "トゲ", '茨' to "イバラ", '薔' to "バ",
        '薇' to "ラ", '蕾' to "ツボミ", '萼' to "ガク", '蕊' to "シベ", '蔓' to "ツル",
        '蔦' to "ツタ", '苔' to "コケ", '雫' to "シズク", '沫' to "マツ", '澱' to "ヨド",
        '滓' to "カス", '塵' to "チリ", '埃' to "ホコリ", '煤' to "スス", '錆' to "サビ",
        '痕' to "コン", '痣' to "アザ", '疵' to "キズ", '瘡' to "カサ", '瘤' to "コブ",
        '骸' to "ガイ", '屍' to "シ", '棺' to "カン", '柩' to "ヒツギ", '墓' to "ハカ",
        '碑' to "ヒ", '塔' to "トウ", '砦' to "トリデ", '城' to "シロ", '墟' to "キョ",
        '廃' to "ハイ", '毀' to "キ", '脆' to "モロ", '儚' to "ハカナ", '歪' to "ユガ",
        '軋' to "キシ", '滲' to "ニジ", '零' to "レイ", '溢' to "イツ", '渇' to "カツ",
        '枯' to "コ", '朽' to "キュウ", '褪' to "タイ", '燻' to "クン", '淀' to "ヨド",
        '濁' to "ダク", '澄' to "チョウ", '凛' to "リン", '凜' to "リン", '冴' to "サエ",
        '凍' to "トウ", '凄' to "セイ", '惨' to "サン", '酷' to "コク", '烈' to "レツ",
        '猛' to "モウ", '狂' to "キョウ", '痴' to "チ", '愚' to "グ", '傲' to "ゴウ",
        '慢' to "マン", '臆' to "オク", '怯' to "キョウ", '鬱' to "ウツ", '憂' to "ユウ",
        '愁' to "シュウ", '哀' to "アイ", '悲' to "ヒ", '寂' to "セキ", '虚' to "キョ",
        '空' to "クウ", '無' to "ム", '零' to "ゼロ", '壱' to "イチ", '弐' to "ニ",
        '参' to "サン", '肆' to "シ", '伍' to "ゴ", '陸' to "ロク", '漆' to "シチ",
        '捌' to "ハチ", '玖' to "キュウ", '拾' to "ジュウ", '萬' to "マン", '億' to "オク",
        '兆' to "チョウ", '京' to "ケイ"
    )

    fun containsJapanese(text: String): Boolean {
        for (ch in text) {
            if (isJapaneseOrCjkChar(ch)) return true
        }
        return false
    }

    internal fun isJapaneseOrCjkChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x3040..0x309F || // Hiragana
            code in 0x30A0..0x30FF ||    // Katakana
            code in 0x31F0..0x31FF ||    // Katakana Phonetic Extensions
            code in 0xFF66..0xFF9F ||    // Halfwidth Katakana
            code in 0x4E00..0x9FFF ||    // CJK Unified Ideographs
            code in 0x3400..0x4DBF ||    // CJK Extension A
            code in 0xF900..0xFAFF ||    // CJK Compatibility Ideographs
            ch == '々'
    }

    private fun isKanjiChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF
    }

    private fun isKanaChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x3041..0x3096) ||
            (code in 0x30A1..0x30FA) ||
            (code in 0x31F0..0x31FF) ||
            ch == 'ー'
    }

    fun hiraganaToKatakana(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch in '\u3041'..'\u3096') {
                sb.append((ch.code + 0x60).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Normalizes halfwidth katakana (including dakuten/handakuten), fullwidth ASCII/punctuation,
     * kana iteration marks (`ゝ`/`ゞ`/`ヽ`/`ヾ`), and Simplified Chinese characters commonly
     * found in NetEase/Kugou lyrics (`作词`, `编曲`, etc.).
     */
    internal fun normalizeForTokenization(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            // Halfwidth Katakana + optional combining dakuten/handakuten
            val fullKana = HALFWIDTH_KANA_BASE[ch]
            if (fullKana != null) {
                val next = text.getOrNull(i + 1)
                if (next == 'ﾞ' && DAKUTEN_MAP.containsKey(fullKana)) {
                    sb.append(DAKUTEN_MAP[fullKana])
                    i += 2
                    continue
                }
                if (next == 'ﾟ' && HANDAKUTEN_MAP.containsKey(fullKana)) {
                    sb.append(HANDAKUTEN_MAP[fullKana])
                    i += 2
                    continue
                }
                sb.append(fullKana)
                i++
                continue
            }
            if (ch == 'ﾞ' || ch == 'ﾟ') {
                i++
                continue
            }

            // Kana iteration marks
            if (ch == 'ゝ' || ch == 'ゞ' || ch == 'ヽ' || ch == 'ヾ') {
                val prev = sb.lastOrNull()
                if (prev != null && isKanaChar(prev)) {
                    val prevKata = hiraganaToKatakana(prev.toString()).first()
                    val repeated = if (ch == 'ゞ' || ch == 'ヾ') {
                        DAKUTEN_MAP[prevKata] ?: prevKata
                    } else {
                        prevKata
                    }
                    sb.append(repeated)
                }
                i++
                continue
            }

            // Simplified Chinese -> Japanese Kanji
            val jpKanji = SIMPLIFIED_TO_JP_KANJI[ch]
            if (jpKanji != null) {
                sb.append(jpKanji)
                i++
                continue
            }

            // Fullwidth ASCII letters/digits/symbols & JP punctuation
            when (ch) {
                '\u3000' -> sb.append(' ')
                '、' -> sb.append(", ")
                '。' -> sb.append(". ")
                '・' -> sb.append(' ')
                '「', '」', '『', '』' -> sb.append('"')
                '【' -> sb.append('[')
                '】' -> sb.append(']')
                '〜', '～' -> sb.append('~')
                '…' -> sb.append("...")
                '―', '—', '–' -> sb.append('-')
                in '\uFF01'..'\uFF5E' -> sb.append((ch.code - 0xFEE0).toChar())
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    fun kanaToHepburnRomaji(kanaInput: String, nextFirstKanaChar: Char? = null): String {
        val katakana = hiraganaToKatakana(kanaInput)
        val out = StringBuilder(katakana.length * 2)
        var i = 0
        while (i < katakana.length) {
            val ch = katakana[i]

            // Sokuon (small tsu): double next consonant (or 't' before 'ch')
            if (ch == 'ッ') {
                val peek = if (i + 1 < katakana.length) {
                    peekRomajiStart(katakana.substring(i + 1))
                } else {
                    nextFirstKanaChar?.let { peekRomajiStart(hiraganaToKatakana(it.toString())) }
                }
                if (!peek.isNullOrEmpty()) {
                    val doubleChar = when {
                        peek.startsWith("ch") -> 't'
                        peek[0] in 'a'..'z' && peek[0] !in charArrayOf('a', 'i', 'u', 'e', 'o', 'n') -> peek[0]
                        else -> null
                    }
                    if (doubleChar != null) out.append(doubleChar)
                }
                i++
                continue
            }

            // Chouonpu (long vowel mark 'ー'): repeat preceding vowel
            if (ch == 'ー') {
                val lastVowel = out.lastOrNull()?.takeIf { it in charArrayOf('a', 'i', 'u', 'e', 'o') }
                if (lastVowel != null) {
                    out.append(lastVowel)
                }
                i++
                continue
            }

            // Digraph check
            if (i + 1 < katakana.length) {
                val pair = katakana.substring(i, i + 2)
                val digraph = KANA_DIGRAPHS[pair]
                if (digraph != null) {
                    out.append(digraph)
                    i += 2
                    continue
                }
            }

            // Syllabic N ('ン') before vowel or 'y' gets apostrophe separator in Hepburn (e.g. sen'en, shin'ya)
            if (ch == 'ン') {
                out.append('n')
                val nextPeek = if (i + 1 < katakana.length) {
                    peekRomajiStart(katakana.substring(i + 1))
                } else {
                    null
                }
                if (!nextPeek.isNullOrEmpty() && nextPeek[0] in charArrayOf('a', 'i', 'u', 'e', 'o', 'y')) {
                    out.append('\'')
                }
                i++
                continue
            }

            // Single kana or passthrough
            val single = KANA_SINGLE[ch]
            if (single != null) {
                out.append(single)
            } else {
                out.append(ch)
            }
            i++
        }
        return out.toString()
    }

    private fun peekRomajiStart(kanaFragment: String): String {
        if (kanaFragment.isEmpty()) return ""
        if (kanaFragment.length >= 2) {
            KANA_DIGRAPHS[kanaFragment.substring(0, 2)]?.let { return it }
        }
        return KANA_SINGLE[kanaFragment[0]] ?: ""
    }

    fun toRomaji(text: String, nextHint: String? = null): String {
        if (text.isBlank()) return ""
        val normalized = normalizeForTokenization(text)
        if (!containsJapanese(normalized)) return cleanRomajiSpacing(normalized)

        val tokens = tokenizer.tokenize(normalized)
        if (tokens.isEmpty()) return cleanRomajiSpacing(normalized)

        val resolvedReadings = Array(tokens.size) { "" }
        for (idx in tokens.indices) {
            val prevReading = if (idx > 0) resolvedReadings[idx - 1] else ""
            resolvedReadings[idx] = resolveTokenReadingKatakana(tokens[idx], prevReading)
        }

        val normalizedNextHint = nextHint?.let { normalizeForTokenization(it) }
        val parts = mutableListOf<String>()
        for (idx in tokens.indices) {
            val token = tokens[idx]
            val surface = token.surface.orEmpty()
            if (surface.isBlank()) continue

            if (!containsJapanese(surface)) {
                val trimmed = surface.trim()
                if (trimmed.isNotEmpty()) {
                    if (parts.isNotEmpty() && trimmed.all { !it.isLetterOrDigit() }) {
                        parts[parts.lastIndex] = parts.last() + trimmed
                    } else {
                        parts.add(trimmed)
                    }
                }
                continue
            }

            val readingKana = resolvedReadings[idx]
            val nextKanaChar = when {
                idx + 1 < tokens.size -> resolvedReadings[idx + 1].firstOrNull()
                !normalizedNextHint.isNullOrBlank() -> tokenizeFirstKana(normalizedNextHint)
                else -> null
            }

            val roma = kanaToHepburnRomaji(readingKana, nextKanaChar).trim()
            if (roma.isNotEmpty()) {
                val prevEndsWithSokuon = idx > 0 && resolvedReadings[idx - 1].endsWith("ッ")
                val pos1 = token.partOfSpeechLevel1
                val pos2 = token.partOfSpeechLevel2
                // Conjugation suffixes (て, た, だっ, ます...) belong to the previous word
                val isSuffix = pos1 == "助動詞" || (pos1 == "助詞" && pos2 == "接続助詞")
                // Attach punctuation / sokuon-continuations / suffixes / kanji repeat '々' directly to previous word
                if (parts.isNotEmpty() &&
                    (roma.all { !it.isLetterOrDigit() } || prevEndsWithSokuon || isSuffix || surface == "々")
                ) {
                    parts[parts.lastIndex] = parts.last() + roma
                } else {
                    parts.add(roma)
                }
            }
        }
        return cleanRomajiSpacing(parts.joinToString(" "))
    }

    private fun cleanRomajiSpacing(raw: String): String {
        return raw
            .replace(Regex("""\s+([,!?.'’])"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun tokenizeFirstKana(normalizedHint: String): Char? {
        if (!containsJapanese(normalizedHint)) return null
        val firstToken = tokenizer.tokenize(normalizedHint).firstOrNull() ?: return null
        return resolveTokenReadingKatakana(firstToken, "").firstOrNull()
    }

    private fun resolveTokenReadingKatakana(token: Token, prevReading: String): String {
        val surface = token.surface.orEmpty()
        if (surface == "々") {
            return prevReading
        }
        if (token.partOfSpeechLevel1 == "助詞") {
            when (surface) {
                "は" -> return "ワ"
                "へ" -> return "エ"
                "を" -> return "オ"
            }
        }
        val reading = token.reading
        if (!reading.isNullOrBlank() && reading != "*" && !reading.any(::isKanjiChar) && '々' !in reading) {
            return hiraganaToKatakana(reading)
        }
        return resolveUnknownSurfaceKatakana(surface, prevReading)
    }

    /**
     * Multi-stage fallback when Kuromoji returns `"*"` for a token surface:
     * 1. Exact/prefix match in [FALLBACK_COMPOUND_KANA]
     * 2. Kanji iteration mark (`々`) repetition
     * 3. Kana vs Kanji segment splitting & single-kanji Kuromoji + [FALLBACK_KANJI_KANA] lookup
     */
    private fun resolveUnknownSurfaceKatakana(surface: String, prevReading: String): String {
        if (surface == "々" && prevReading.isNotBlank()) {
            return prevReading
        }
        FALLBACK_COMPOUND_KANA[surface]?.let { return it }

        val out = StringBuilder(surface.length * 3)
        var i = 0
        var lastKanjiReading = prevReading
        while (i < surface.length) {
            // Longest prefix match in FALLBACK_COMPOUND_KANA (length 4 down to 2)
            var matchedCompound = false
            val maxLen = minOf(4, surface.length - i)
            for (len in maxLen downTo 2) {
                val sub = surface.substring(i, i + len)
                val comp = FALLBACK_COMPOUND_KANA[sub]
                if (comp != null) {
                    out.append(comp)
                    lastKanjiReading = comp
                    i += len
                    matchedCompound = true
                    break
                }
            }
            if (matchedCompound) continue

            val ch = surface[i]
            when {
                ch == '々' -> {
                    if (lastKanjiReading.isNotBlank()) {
                        out.append(lastKanjiReading)
                    }
                }
                isKanaChar(ch) -> {
                    out.append(hiraganaToKatakana(ch.toString()))
                }
                isKanjiChar(ch) -> {
                    val singleReading = resolveSingleKanjiKatakana(ch)
                    out.append(singleReading)
                    lastKanjiReading = singleReading
                }
                else -> {
                    out.append(ch)
                }
            }
            i++
        }
        return out.toString()
    }

    private fun resolveSingleKanjiKatakana(kanji: Char): String {
        // First ask Kuromoji for the single kanji (it knows most Jouyou kanji individually)
        val kuromojiSingle = tokenizer.tokenize(kanji.toString())
            .firstOrNull()
            ?.reading
            ?.takeIf { it.isNotBlank() && it != "*" && !it.any(::isKanjiChar) }
        if (kuromojiSingle != null) {
            return hiraganaToKatakana(kuromojiSingle)
        }
        // Then fall back to our curated J-Pop / 2010-Jouyou kanji dictionary
        FALLBACK_KANJI_KANA[kanji]?.let { return it }
        return kanji.toString()
    }

    /**
     * Populates [SyncedLyrics.hasJapanese] and computes Hepburn Romaji for lines and
     * syllables. Also sanitizes any provider-supplied Romaji (e.g. NetEase `romalrc` or
     * Kugou native Romaji) that still contains unconverted Japanese/CJK characters.
     */
    fun enrichWithRomaji(lyrics: SyncedLyrics): SyncedLyrics {
        val hasJp = lyrics.lines.any { line ->
            containsJapanese(line.text) || line.syllables.any { containsJapanese(it.text) }
        }
        if (!hasJp) {
            return lyrics.copy(hasJapanese = false)
        }

        val enrichedLines = lyrics.lines.map { line ->
            val updatedRomaji = when {
                !line.romaji.isNullOrBlank() -> {
                    val existing = line.romaji
                    if (containsJapanese(existing)) {
                        toRomaji(existing)
                    } else {
                        cleanRomajiSpacing(normalizeForTokenization(existing))
                    }
                }
                containsJapanese(line.text) -> toRomaji(line.text)
                else -> line.romaji
            }

            val updatedSyllables = if (line.syllables.isEmpty()) {
                emptyList()
            } else {
                enrichSyllablesRomaji(line.syllables)
            }

            line.copy(
                romaji = updatedRomaji,
                syllables = updatedSyllables
            )
        }
        return lyrics.copy(hasJapanese = true, lines = enrichedLines)
    }

    /**
     * Converts syllables to Romaji using full-line Kuromoji context whenever possible so
     * split kanji+okurigana syllables like `憎|しみの`, `諦|めて`, `紡|いだ`, or `苛|まれ`
     * receive their exact contextual reading (`niku`, `akira`, `tsumu`, `saina`).
     */
    private fun enrichSyllablesRomaji(syllables: List<LyricSyllable>): List<LyricSyllable> {
        val contextualKana = computeContextualSyllableKatakana(syllables)
        return syllables.mapIndexed { idx, syl ->
            if (!syl.romaji.isNullOrBlank()) {
                if (containsJapanese(syl.romaji)) {
                    syl.copy(romaji = toRomaji(syl.romaji, nextHint = syllables.getOrNull(idx + 1)?.text))
                } else {
                    syl
                }
            } else if (!containsJapanese(syl.text)) {
                syl
            } else {
                val nextText = syllables.getOrNull(idx + 1)?.text
                val ctxKana = contextualKana.getOrNull(idx)
                val converted = if (!ctxKana.isNullOrBlank() && !ctxKana.any(::isKanjiChar)) {
                    val nextKanaChar = contextualKana.getOrNull(idx + 1)?.firstOrNull()
                        ?: nextText?.let { tokenizeFirstKana(normalizeForTokenization(it)) }
                    cleanRomajiSpacing(kanaToHepburnRomaji(ctxKana, nextKanaChar))
                } else {
                    toRomaji(syl.text, nextHint = nextText)
                }
                val trailingSpace = if (syl.text.endsWith(" ")) " " else ""
                val finalRoma = if (trailingSpace.isNotEmpty() || idx < syllables.lastIndex) {
                    converted.trimEnd() + " "
                } else {
                    converted
                }
                syl.copy(romaji = finalRoma)
            }
        }
    }

    /**
     * Tokenizes the joined line once so Kuromoji sees complete words/particles across
     * syllable boundaries, then projects each token's Katakana reading back onto the
     * syllables whose character spans overlap it.
     */
    private fun computeContextualSyllableKatakana(syllables: List<LyricSyllable>): List<String?> {
        val normalizedTexts = syllables.map { normalizeForTokenization(it.text) }
        val fullLine = normalizedTexts.joinToString("")
        if (!containsJapanese(fullLine)) return List(syllables.size) { null }

        val tokens = tokenizer.tokenize(fullLine)
        if (tokens.isEmpty()) return List(syllables.size) { null }

        // Resolve full-line token readings with sequential prevReading context
        val tokenReadings = Array(tokens.size) { "" }
        val tokenStarts = IntArray(tokens.size)
        val tokenEnds = IntArray(tokens.size)
        var cursor = 0
        for (i in tokens.indices) {
            val surf = tokens[i].surface.orEmpty()
            val pos = fullLine.indexOf(surf, cursor).takeIf { it >= 0 } ?: cursor
            tokenStarts[i] = pos
            tokenEnds[i] = pos + surf.length
            cursor = tokenEnds[i]
            tokenReadings[i] = resolveTokenReadingKatakana(tokens[i], if (i > 0) tokenReadings[i - 1] else "")
        }

        // Compute syllable spans in fullLine
        val sylStarts = IntArray(syllables.size)
        val sylEnds = IntArray(syllables.size)
        var sCursor = 0
        for (i in normalizedTexts.indices) {
            sylStarts[i] = sCursor
            sCursor += normalizedTexts[i].length
            sylEnds[i] = sCursor
        }

        val perSyllable = Array(syllables.size) { StringBuilder() }
        for (tIdx in tokens.indices) {
            val tStart = tokenStarts[tIdx]
            val tEnd = tokenEnds[tIdx]
            if (tEnd <= tStart) continue
            val tSurf = tokens[tIdx].surface.orEmpty()
            val tRead = tokenReadings[tIdx]

            // Find all syllables overlapping [tStart, tEnd)
            val overlapping = mutableListOf<Int>()
            for (sIdx in syllables.indices) {
                if (sylEnds[sIdx] > tStart && sylStarts[sIdx] < tEnd) {
                    overlapping.add(sIdx)
                }
            }
            if (overlapping.isEmpty()) continue

            if (overlapping.size == 1) {
                perSyllable[overlapping[0]].append(tRead)
            } else {
                // Token spans multiple syllables (e.g. "憎しみ" across ["憎", "しみの"], "諦めて" across ["諦", "めて"])
                val slices = overlapping.map { sIdx ->
                    val segStart = maxOf(tStart, sylStarts[sIdx]) - tStart
                    val segEnd = minOf(tEnd, sylEnds[sIdx]) - tStart
                    sIdx to tSurf.substring(segStart, segEnd)
                }
                val allocated = distributeTokenReadingAcrossSlices(tSurf, tRead, slices.map { it.second })
                for (k in slices.indices) {
                    perSyllable[slices[k].first].append(allocated[k])
                }
            }
        }

        return perSyllable.map { sb ->
            val str = sb.toString().trim()
            if (str.isBlank() || str.any(::isKanjiChar)) null else str
        }
    }

    /**
     * Distributes a token's full Katakana reading across its sub-slices when a syllable
     * boundary cuts inside a single Kuromoji token (for example, `憎しみ` (`ニクシミ`) split
     * into `["憎", "しみ"]` -> `["ニク", "シミ"]`).
     */
    private fun distributeTokenReadingAcrossSlices(
        tokenSurface: String,
        tokenReadingKata: String,
        slices: List<String>
    ): List<String> {
        val result = Array(slices.size) { "" }
        var remRead = tokenReadingKata

        // 1. Peel matching pure-kana prefixes from the left
        var left = 0
        while (left < slices.size && slices[left].all { isKanaChar(it) || it.isWhitespace() }) {
            val kata = hiraganaToKatakana(slices[left]).trim()
            if (kata.isNotEmpty() && remRead.startsWith(kata)) {
                result[left] = kata
                remRead = remRead.removePrefix(kata)
                left++
            } else {
                break
            }
        }

        // 2. Peel matching pure-kana suffixes from the right
        var right = slices.lastIndex
        while (right >= left && slices[right].all { isKanaChar(it) || it.isWhitespace() }) {
            val kata = hiraganaToKatakana(slices[right]).trim()
            if (kata.isNotEmpty() && remRead.endsWith(kata)) {
                result[right] = kata
                remRead = remRead.removeSuffix(kata)
                right--
            } else {
                break
            }
        }

        if (left > right) return result.toList()

        // 3. If exactly one slice remains in the middle, it owns the entire remaining reading!
        if (left == right) {
            result[left] = remRead
            return result.toList()
        }

        // 4. Multiple slices remain (e.g. "全" + "部" from "全部" = "ゼンブ", or "憎" + "しみの" where
        //    "しみの" contains "しみ" inside this token): resolve each slice individually if kana-peeling
        //    couldn't isolate it cleanly.
        val remainingSlices = (left..right).map { slices[it] }
        val fallbackEach = remainingSlices.map { slice ->
            if (slice.all(::isKanaChar)) {
                hiraganaToKatakana(slice)
            } else {
                val subTokens = tokenizer.tokenize(slice)
                subTokens.joinToString("") { resolveTokenReadingKatakana(it, "") }
            }
        }
        // Check if concatenated fallback length matches or proportionally split remRead
        for (idx in remainingSlices.indices) {
            result[left + idx] = fallbackEach[idx]
        }
        return result.toList()
    }
}
