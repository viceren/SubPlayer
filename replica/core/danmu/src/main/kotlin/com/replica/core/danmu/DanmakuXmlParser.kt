package com.replica.core.danmu

import javax.xml.parsers.DocumentBuilderFactory

/**
 * 解析 dandanplay / Bilibili 标准 XML 弹幕：
 * `<i><d p="time,type,size,color,timestamp,pool,userhash,danmakuId">文本</d></i>`
 */
object DanmakuXmlParser {

    /** 解析失败返回空列表（不抛异常，避免一条坏弹幕毁掉整个播放）。 */
    fun parse(xml: String): List<Danmaku> {
        if (xml.isBlank()) return emptyList()
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                // 防 XXE：关闭外部实体/DTD
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            val doc = factory.newDocumentBuilder().parse(xml.byteInputStream(Charsets.UTF_8))
            val nodes = doc.getElementsByTagName("d")
            (0 until nodes.length).mapNotNull { i ->
                val node = nodes.item(i)
                val p = node.attributes?.getNamedItem("p")?.nodeValue ?: return@mapNotNull null
                val parts = p.split(",")
                if (parts.size < 4) return@mapNotNull null
                val time = parts[0].toDoubleOrNull() ?: return@mapNotNull null
                val type = parts[1].toIntOrNull() ?: 1
                val size = parts[2].toIntOrNull() ?: 25
                val color = parts[3].toIntOrNull() ?: 0xFFFFFF
                val text = node.textContent.orEmpty()
                if (text.isBlank()) null else Danmaku(time, type, size, color, text)
            }
        }.getOrDefault(emptyList())
    }
}
