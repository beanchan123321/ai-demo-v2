//! 多格式非结构化文档解析路由（纯 Rust + 可选外部版面解析服务）。
//!
//! 对齐 Java `DocumentParserRouter`：
//! - `.md` / `.txt` / `.csv` / `.json` / `.yaml` / `.html`：纯文本/Markdown 直接解析；
//! - `.xlsx` / `.xls` / `.ods`：使用 `calamine` 零拷贝读取全部 Sheet 并转为 Markdown 表格；
//! - `.docx` / `.pptx`：使用 `zip`（内置 32 MB 解压上限防 ZIP 炸弹）+ `quick-xml` 提取段落文本；
//! - `.pdf`：优先调用可选外部版面解析服务（MinerU / Docling / PaddleOCR），未配置时降级内置 PDF 文本流提取。

use crate::cleaning::validate_file_security;
use calamine::{open_workbook_auto_from_rs, Data, Reader};
use gateway_kernel::GatewayError;
use quick_xml::events::Event;
use quick_xml::Reader as XmlReader;
use std::io::{Cursor, Read};
use std::time::Duration;
use tracing::warn;
use zip::ZipArchive;

/// ZIP 解压累计字节硬上限（32 MB），防止 ZIP 炸弹耗尽内存。
const MAX_ZIP_UNCOMPRESSED_BYTES: usize = 32 * 1024 * 1024;

/// 解析后的文档结构。
#[derive(Debug, Clone)]
pub struct ParsedDocument {
    pub file_type: String,
    pub raw_text: String,
    pub parser_used: String,
}

/// 按扩展名与魔数自动路由文档解析器。
pub async fn parse_document_bytes(
    http: &reqwest::Client,
    external_parser_url: Option<&str>,
    filename: &str,
    bytes: &[u8],
) -> Result<ParsedDocument, GatewayError> {
    validate_file_security(filename, bytes)?;

    let ext = filename
        .rsplit('.')
        .next()
        .map(|s| s.trim().to_lowercase())
        .unwrap_or_else(|| "txt".to_string());

    match ext.as_str() {
        "md" | "markdown" | "txt" | "csv" | "json" | "yaml" | "yml" | "xml" | "html" | "htm" => {
            let text = String::from_utf8_lossy(bytes).into_owned();
            Ok(ParsedDocument {
                file_type: ext.to_uppercase(),
                raw_text: text,
                parser_used: "PLAIN_TEXT_RUST".to_string(),
            })
        }
        "xlsx" | "xls" | "ods" => {
            let owned = bytes.to_vec();
            let text = tokio::task::spawn_blocking(move || parse_spreadsheet(&owned))
                .await
                .map_err(|e| GatewayError::Internal(format!("表格解析任务异常: {}", e)))??;
            Ok(ParsedDocument {
                file_type: ext.to_uppercase(),
                raw_text: text,
                parser_used: "CALAMINE_RUST".to_string(),
            })
        }
        "docx" => {
            let owned = bytes.to_vec();
            let text = tokio::task::spawn_blocking(move || {
                parse_ooxml_zip(&owned, &["word/document.xml"], b"t")
            })
            .await
            .map_err(|e| GatewayError::Internal(format!("DOCX 解析任务异常: {}", e)))??;
            Ok(ParsedDocument {
                file_type: "DOCX".to_string(),
                raw_text: text,
                parser_used: "OOXML_RUST".to_string(),
            })
        }
        "pptx" => {
            let owned = bytes.to_vec();
            let text = tokio::task::spawn_blocking(move || parse_pptx_zip(&owned))
                .await
                .map_err(|e| GatewayError::Internal(format!("PPTX 解析任务异常: {}", e)))??;
            Ok(ParsedDocument {
                file_type: "PPTX".to_string(),
                raw_text: text,
                parser_used: "OOXML_RUST".to_string(),
            })
        }
        "pdf" => {
            if let Some(url) = external_parser_url
                .map(str::trim)
                .filter(|s| !s.is_empty())
            {
                match call_external_layout_parser(http, url, filename, bytes).await {
                    Ok(text) if !text.trim().is_empty() => {
                        return Ok(ParsedDocument {
                            file_type: "PDF".to_string(),
                            raw_text: text,
                            parser_used: "EXTERNAL_LAYOUT_PARSER".to_string(),
                        });
                    }
                    Ok(_) => warn!(filename, "external layout parser returned empty text, falling back"),
                    Err(e) => warn!(error = %e, filename, "external layout parser failed, falling back"),
                }
            }
            let owned = bytes.to_vec();
            let text = tokio::task::spawn_blocking(move || extract_basic_pdf_text(&owned))
                .await
                .map_err(|e| GatewayError::Internal(format!("PDF 文本提取任务异常: {}", e)))?;
            if text.trim().is_empty() {
                return Err(GatewayError::BadRequest(
                    "该 PDF 为扫描件或编码字体文档，请配置 externalParserUrl（如 MinerU/Docling）以启用版面解析".to_string(),
                ));
            }
            Ok(ParsedDocument {
                file_type: "PDF".to_string(),
                raw_text: text,
                parser_used: "PDF_BASIC_RUST".to_string(),
            })
        }
        _ => {
            let text = String::from_utf8_lossy(bytes).into_owned();
            Ok(ParsedDocument {
                file_type: ext.to_uppercase(),
                raw_text: text,
                parser_used: "FALLBACK_UTF8".to_string(),
            })
        }
    }
}

fn parse_spreadsheet(bytes: &[u8]) -> Result<String, GatewayError> {
    let cursor = Cursor::new(bytes);
    let mut wb = open_workbook_auto_from_rs(cursor)
        .map_err(|e| GatewayError::BadRequest(format!("电子表格解析失败: {}", e)))?;

    let sheet_names = wb.sheet_names().to_vec();
    let mut out = String::new();
    for name in sheet_names {
        if let Ok(range) = wb.worksheet_range(&name) {
            if range.is_empty() {
                continue;
            }
            out.push_str(&format!("## Sheet: {}\n\n", name));
            for (row_idx, row) in range.rows().enumerate() {
                let cells: Vec<String> = row.iter().map(format_cell).collect();
                if cells.iter().all(|c| c.is_empty()) {
                    continue;
                }
                out.push_str("| ");
                out.push_str(&cells.join(" | "));
                out.push_str(" |\n");
                if row_idx == 0 {
                    let sep = vec!["---"; cells.len()].join(" | ");
                    out.push_str(&format!("| {} |\n", sep));
                }
            }
            out.push('\n');
        }
    }
    Ok(out)
}

fn format_cell(cell: &Data) -> String {
    match cell {
        Data::Empty => String::new(),
        Data::String(s) => s.replace('|', "\\|").replace('\n', " ").trim().to_string(),
        Data::Float(f) => format!("{}", f),
        Data::Int(i) => i.to_string(),
        Data::Bool(b) => b.to_string(),
        Data::DateTime(dt) => format!("{}", dt),
        Data::DateTimeIso(s) | Data::DurationIso(s) => s.clone(),
        Data::Error(e) => format!("{:?}", e),
    }
}

fn parse_ooxml_zip(
    bytes: &[u8],
    entry_names: &[&str],
    text_tag_local: &[u8],
) -> Result<String, GatewayError> {
    let mut archive = ZipArchive::new(Cursor::new(bytes))
        .map_err(|e| GatewayError::BadRequest(format!("OOXML 压缩包损坏: {}", e)))?;

    let mut total_read = 0usize;
    let mut out = String::new();

    for name in entry_names {
        if let Ok(mut file) = archive.by_name(name) {
            let buf = read_zip_entry_capped(&mut file, &mut total_read)?;
            let text = extract_xml_text(&buf, text_tag_local);
            if !text.is_empty() {
                out.push_str(&text);
                out.push('\n');
            }
        }
    }

    Ok(out)
}

fn parse_pptx_zip(bytes: &[u8]) -> Result<String, GatewayError> {
    let mut archive = ZipArchive::new(Cursor::new(bytes))
        .map_err(|e| GatewayError::BadRequest(format!("PPTX 压缩包损坏: {}", e)))?;

    let mut slide_names: Vec<String> = Vec::new();
    for i in 0..archive.len() {
        if let Ok(file) = archive.by_index(i) {
            let name = file.name().to_string();
            if name.starts_with("ppt/slides/slide") && name.ends_with(".xml") {
                slide_names.push(name);
            }
        }
    }
    slide_names.sort_by_key(|name| {
        name.trim_start_matches("ppt/slides/slide")
            .trim_end_matches(".xml")
            .parse::<u32>()
            .unwrap_or(u32::MAX)
    });

    let mut total_read = 0usize;
    let mut out = String::new();
    for (idx, name) in slide_names.iter().enumerate() {
        if let Ok(mut file) = archive.by_name(name) {
            let buf = read_zip_entry_capped(&mut file, &mut total_read)?;
            let text = extract_xml_text(&buf, b"t");
            if !text.trim().is_empty() {
                out.push_str(&format!("## Slide {}\n{}\n\n", idx + 1, text.trim()));
            }
        }
    }
    Ok(out)
}

fn read_zip_entry_capped<R: Read>(
    reader: &mut R,
    total_read: &mut usize,
) -> Result<Vec<u8>, GatewayError> {
    let remaining = MAX_ZIP_UNCOMPRESSED_BYTES.saturating_sub(*total_read);
    let mut buf = Vec::new();
    let mut limited = reader.take((remaining + 1) as u64);
    limited
        .read_to_end(&mut buf)
        .map_err(|e| GatewayError::BadRequest(format!("解压 OOXML 失败: {}", e)))?;
    *total_read += buf.len();
    if *total_read > MAX_ZIP_UNCOMPRESSED_BYTES {
        return Err(GatewayError::BadRequest(
            "压缩文件解压体积超出安全上限（疑似 ZIP 炸弹）".to_string(),
        ));
    }
    Ok(buf)
}

fn extract_xml_text(xml_bytes: &[u8], text_tag_local: &[u8]) -> String {
    let mut reader = XmlReader::from_reader(xml_bytes);
    reader.config_mut().trim_text(false);
    let mut buf = Vec::new();
    let mut in_text = false;
    let mut out = String::new();

    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) => {
                let local = e.local_name();
                if local.as_ref() == text_tag_local {
                    in_text = true;
                }
            }
            Ok(Event::End(ref e)) => {
                let local = e.local_name();
                if local.as_ref() == text_tag_local {
                    in_text = false;
                } else if local.as_ref() == b"p" {
                    out.push('\n');
                }
            }
            Ok(Event::Text(e)) if in_text => {
                if let Ok(t) = e.unescape() {
                    out.push_str(&t);
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
        buf.clear();
    }
    out
}

async fn call_external_layout_parser(
    http: &reqwest::Client,
    url: &str,
    filename: &str,
    bytes: &[u8],
) -> Result<String, GatewayError> {
    let part = reqwest::multipart::Part::bytes(bytes.to_vec())
        .file_name(filename.to_string())
        .mime_str("application/pdf")
        .map_err(|e| GatewayError::Internal(format!("构造 PDF 表单失败: {}", e)))?;
    let form = reqwest::multipart::Form::new().part("file", part);

    let resp = http
        .post(url)
        .timeout(Duration::from_secs(60))
        .multipart(form)
        .send()
        .await
        .map_err(|e| GatewayError::ServiceUnavailable(format!("外部解析服务不可达: {}", e)))?;

    if !resp.status().is_success() {
        return Err(GatewayError::ServiceUnavailable(format!(
            "外部解析服务状态码 {}",
            resp.status()
        )));
    }
    let val: serde_json::Value = resp
        .json()
        .await
        .map_err(|e| GatewayError::Internal(format!("解析外部服务响应失败: {}", e)))?;

    let text = val
        .get("markdown")
        .or_else(|| val.get("text"))
        .or_else(|| val.get("content"))
        .or_else(|| val.get("data").and_then(|d| d.get("markdown")))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    Ok(text)
}

/// 纯 Rust 轻量 PDF 文本流兜底提取（提取明文 `(...) Tj` / `[(...)] TJ` 字符串）。
fn extract_basic_pdf_text(bytes: &[u8]) -> String {
    let raw = String::from_utf8_lossy(bytes);
    let mut out = String::new();
    let mut depth = 0usize;
    let mut cur = String::new();
    let mut escaped = false;

    for c in raw.chars() {
        if depth > 0 {
            if escaped {
                match c {
                    'n' => cur.push('\n'),
                    'r' => cur.push('\r'),
                    't' => cur.push('\t'),
                    _ => cur.push(c),
                }
                escaped = false;
            } else if c == '\\' {
                escaped = true;
            } else if c == '(' {
                depth += 1;
                cur.push(c);
            } else if c == ')' {
                depth -= 1;
                if depth == 0 {
                    let trimmed = cur.trim();
                    if trimmed.chars().count() >= 2
                        && trimmed
                            .chars()
                            .all(|ch| ch == '\n' || ch == '\t' || !ch.is_control())
                    {
                        out.push_str(trimmed);
                        out.push(' ');
                    }
                    cur.clear();
                } else {
                    cur.push(c);
                }
            } else {
                cur.push(c);
            }
        } else if c == '(' {
            depth = 1;
            cur.clear();
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn xml_text_extraction_preserves_paragraphs() {
        let xml = br#"<w:document><w:body><w:p><w:r><w:t>Hello </w:t></w:r><w:r><w:t>World</w:t></w:r></w:p><w:p><w:r><w:t>Second Line</w:t></w:r></w:p></w:body></w:document>"#;
        let text = extract_xml_text(xml, b"t");
        assert!(text.contains("Hello World"));
        assert!(text.contains("Second Line"));
    }

    #[test]
    fn basic_pdf_text_extracts_literal_strings() {
        let pdf = b"%PDF-1.4\nBT (Enterprise Knowledge Base) Tj ET\n";
        let text = extract_basic_pdf_text(pdf);
        assert!(text.contains("Enterprise Knowledge Base"));
    }
}
