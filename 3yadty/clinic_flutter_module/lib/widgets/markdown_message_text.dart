import 'package:flutter/material.dart';

import '../theme/clinic_theme.dart';

/// Zero-dependency, RTL-aware Markdown renderer tailored for AI agent replies
/// (Arabic & English) including streaming chunks.
///
/// Supports headings, bold/italic/bold-italic, strikethrough, inline code,
/// fenced code blocks, links, bullet & numbered lists (with nesting),
/// blockquotes, horizontal rules, and tables.
class MarkdownMessageText extends StatelessWidget {
  const MarkdownMessageText({
    super.key,
    required this.data,
    required this.baseStyle,
    this.isStreaming = false,
  });

  final String data;
  final TextStyle baseStyle;
  final bool isStreaming;

  @override
  Widget build(BuildContext context) {
    final normalized = data.replaceAll('\r\n', '\n').replaceAll('\r', '\n');
    final blocks = _parseBlocks(normalized);

    if (blocks.isEmpty) {
      return const SizedBox.shrink();
    }

    if (blocks.length == 1 && blocks.first is _ParagraphBlock) {
      final p = blocks.first as _ParagraphBlock;
      return SelectableText.rich(
        TextSpan(
          style: baseStyle,
          children: parseMarkdownInline(
            p.text,
            baseStyle: baseStyle,
            isStreaming: isStreaming,
          ),
        ),
      );
    }

    final children = <Widget>[];
    for (var i = 0; i < blocks.length; i++) {
      if (i > 0) {
        final prev = blocks[i - 1];
        final curr = blocks[i];
        final compact = prev is _ListItemBlock && curr is _ListItemBlock;
        children.add(SizedBox(height: compact ? 4 : 8));
      }
      children.add(_buildBlock(blocks[i], isLast: i == blocks.length - 1));
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: children,
    );
  }

  Widget _buildBlock(_MdBlock block, {required bool isLast}) {
    final streaming = isStreaming && isLast;
    switch (block) {
      case _HeadingBlock(:final level, :final text):
        final double fontSize = switch (level) {
          1 => 16,
          2 => 15,
          3 => 14,
          _ => 13.5,
        };
        final headingStyle = baseStyle.copyWith(
          fontFamily: 'Cairo',
          fontWeight: FontWeight.w700,
          fontSize: fontSize,
          height: 1.4,
        );
        return Padding(
          padding: const EdgeInsets.only(top: 2),
          child: SelectableText.rich(
            TextSpan(
              style: headingStyle,
              children: parseMarkdownInline(
                text,
                baseStyle: headingStyle,
                isStreaming: streaming,
              ),
            ),
          ),
        );

      case _ParagraphBlock(:final text):
        return SelectableText.rich(
          TextSpan(
            style: baseStyle,
            children: parseMarkdownInline(
              text,
              baseStyle: baseStyle,
              isStreaming: streaming,
            ),
          ),
        );

      case _ListItemBlock(:final marker, :final text, :final indentLevel):
        final double startPad = (indentLevel.clamp(0, 3)) * 14.0;
        return Padding(
          padding: EdgeInsetsDirectional.only(start: startPad),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Padding(
                padding: const EdgeInsetsDirectional.only(end: 6, top: 1),
                child: Text(
                  marker,
                  style: baseStyle.copyWith(
                    color: ClinicTheme.primary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              Expanded(
                child: SelectableText.rich(
                  TextSpan(
                    style: baseStyle,
                    children: parseMarkdownInline(
                      text,
                      baseStyle: baseStyle,
                      isStreaming: streaming,
                    ),
                  ),
                ),
              ),
            ],
          ),
        );

      case _BlockquoteBlock(:final text):
        final quoteStyle = baseStyle.copyWith(
          color: ClinicTheme.muted,
          fontStyle: FontStyle.italic,
        );
        return Container(
          padding: const EdgeInsetsDirectional.fromSTEB(10, 6, 8, 6),
          decoration: BoxDecoration(
            color: const Color(0xFFF8FAFC),
            borderRadius: BorderRadius.circular(8),
            border: const Border(
              right: BorderSide(color: ClinicTheme.primary, width: 3),
            ),
          ),
          child: SelectableText.rich(
            TextSpan(
              style: quoteStyle,
              children: parseMarkdownInline(
                text,
                baseStyle: quoteStyle,
                isStreaming: streaming,
              ),
            ),
          ),
        );

      case _CodeBlock(:final code):
        return Container(
          width: double.infinity,
          padding: const EdgeInsets.all(10),
          decoration: BoxDecoration(
            color: const Color(0xFFF1F5F9),
            borderRadius: BorderRadius.circular(10),
            border: Border.all(color: ClinicTheme.border),
          ),
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Directionality(
              textDirection: TextDirection.ltr,
              child: SelectableText(
                code,
                style: baseStyle.copyWith(
                  fontFamily: 'monospace',
                  fontSize: 12,
                  height: 1.45,
                  color: ClinicTheme.text,
                ),
              ),
            ),
          ),
        );

      case _HorizontalRuleBlock():
        return const Divider(color: ClinicTheme.border, height: 12, thickness: 1);

      case _TableBlock(:final headers, :final rows):
        final headerStyle = baseStyle.copyWith(
          fontFamily: 'Cairo',
          fontWeight: FontWeight.w700,
          fontSize: 12,
          color: ClinicTheme.onPrimaryContainer,
        );
        final cellStyle = baseStyle.copyWith(fontSize: 12, height: 1.4);
        final colCount = headers.length;
        return SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Container(
            decoration: BoxDecoration(
              border: Border.all(color: ClinicTheme.border),
              borderRadius: BorderRadius.circular(10),
            ),
            clipBehavior: Clip.antiAlias,
            child: Table(
              defaultColumnWidth: const IntrinsicColumnWidth(),
              border: const TableBorder.symmetric(
                inside: BorderSide(color: ClinicTheme.border, width: 0.8),
              ),
              children: [
                TableRow(
                  decoration: const BoxDecoration(
                    color: ClinicTheme.primaryContainer,
                  ),
                  children: List.generate(colCount, (c) {
                    return Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 10,
                        vertical: 7,
                      ),
                      child: Text.rich(
                        TextSpan(
                          style: headerStyle,
                          children: parseMarkdownInline(
                            headers[c],
                            baseStyle: headerStyle,
                          ),
                        ),
                      ),
                    );
                  }),
                ),
                ...rows.map(
                  (row) => TableRow(
                    decoration: const BoxDecoration(color: ClinicTheme.surface),
                    children: List.generate(colCount, (c) {
                      final cellText = c < row.length ? row[c] : '';
                      return Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 10,
                          vertical: 7,
                        ),
                        child: Text.rich(
                          TextSpan(
                            style: cellStyle,
                            children: parseMarkdownInline(
                              cellText,
                              baseStyle: cellStyle,
                            ),
                          ),
                        ),
                      );
                    }),
                  ),
                ),
              ],
            ),
          ),
        );
    }
  }
}

sealed class _MdBlock {
  const _MdBlock();
}

final class _HeadingBlock extends _MdBlock {
  const _HeadingBlock(this.level, this.text);

  final int level;
  final String text;
}

final class _ParagraphBlock extends _MdBlock {
  const _ParagraphBlock(this.text);

  final String text;
}

final class _ListItemBlock extends _MdBlock {
  const _ListItemBlock({
    required this.marker,
    required this.text,
    required this.indentLevel,
  });

  final String marker;
  final String text;
  final int indentLevel;
}

final class _BlockquoteBlock extends _MdBlock {
  const _BlockquoteBlock(this.text);

  final String text;
}

final class _CodeBlock extends _MdBlock {
  const _CodeBlock(this.code);

  final String code;
}

final class _HorizontalRuleBlock extends _MdBlock {
  const _HorizontalRuleBlock();
}

final class _TableBlock extends _MdBlock {
  const _TableBlock({required this.headers, required this.rows});

  final List<String> headers;
  final List<List<String>> rows;
}

final RegExp _headingRegex = RegExp(r'^(#{1,6})\s+(.+?)\s*#*$');
final RegExp _hrRegex = RegExp(r'^\s*([-*_])(?:\s*\1){2,}\s*$');
final RegExp _unorderedListRegex = RegExp(r'^(\s*)[-*+•]\s+(.*)$');
final RegExp _orderedListRegex = RegExp(r'^(\s*)([0-9٠-٩]+[.)])\s+(.*)$');
final RegExp _blockquoteRegex = RegExp(r'^\s*>\s?(.*)$');
final RegExp _tableSeparatorRegex = RegExp(
  r'^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$',
);

List<String> _splitTableRow(String line) {
  var trimmed = line.trim();
  if (trimmed.startsWith('|')) trimmed = trimmed.substring(1);
  if (trimmed.endsWith('|')) trimmed = trimmed.substring(0, trimmed.length - 1);
  return trimmed.split('|').map((cell) => cell.trim()).toList();
}

List<_MdBlock> _parseBlocks(String input) {
  final lines = input.split('\n');
  final blocks = <_MdBlock>[];
  final paragraphLines = <String>[];

  void flushParagraph() {
    if (paragraphLines.isEmpty) return;
    blocks.add(_ParagraphBlock(paragraphLines.join('\n')));
    paragraphLines.clear();
  }

  var i = 0;
  while (i < lines.length) {
    final line = lines[i];
    final trimmed = line.trim();

    // Blank line splits paragraphs
    if (trimmed.isEmpty) {
      flushParagraph();
      i++;
      continue;
    }

    // Fenced code block (``` ... ```)
    if (trimmed.startsWith('```')) {
      flushParagraph();
      final codeLines = <String>[];
      i++;
      while (i < lines.length && !lines[i].trim().startsWith('```')) {
        codeLines.add(lines[i]);
        i++;
      }
      if (i < lines.length && lines[i].trim().startsWith('```')) {
        i++;
      }
      blocks.add(_CodeBlock(codeLines.join('\n')));
      continue;
    }

    // Markdown table (header + separator row)
    if (trimmed.contains('|') &&
        i + 1 < lines.length &&
        _tableSeparatorRegex.hasMatch(lines[i + 1])) {
      flushParagraph();
      final headers = _splitTableRow(line);
      i += 2;
      final rows = <List<String>>[];
      while (i < lines.length) {
        final rowLine = lines[i].trim();
        if (rowLine.isEmpty || !rowLine.contains('|')) break;
        rows.add(_splitTableRow(rowLine));
        i++;
      }
      blocks.add(_TableBlock(headers: headers, rows: rows));
      continue;
    }

    // Horizontal rule
    if (_hrRegex.hasMatch(line)) {
      flushParagraph();
      blocks.add(const _HorizontalRuleBlock());
      i++;
      continue;
    }

    // Heading (# .. ######)
    final headingMatch = _headingRegex.firstMatch(trimmed);
    if (headingMatch != null) {
      flushParagraph();
      final level = headingMatch.group(1)!.length;
      final text = headingMatch.group(2)!.trim();
      blocks.add(_HeadingBlock(level, text));
      i++;
      continue;
    }

    // Blockquote (> ...)
    final quoteMatch = _blockquoteRegex.firstMatch(line);
    if (quoteMatch != null) {
      flushParagraph();
      final quoteLines = <String>[quoteMatch.group(1)!];
      i++;
      while (i < lines.length) {
        final nextQuote = _blockquoteRegex.firstMatch(lines[i]);
        if (nextQuote == null) break;
        quoteLines.add(nextQuote.group(1)!);
        i++;
      }
      blocks.add(_BlockquoteBlock(quoteLines.join('\n')));
      continue;
    }

    // Unordered list item (-, *, +, •)
    final ulMatch = _unorderedListRegex.firstMatch(line);
    if (ulMatch != null) {
      flushParagraph();
      final spaces = ulMatch.group(1)!.length;
      final text = ulMatch.group(2)!.trim();
      blocks.add(
        _ListItemBlock(
          marker: '•',
          text: text,
          indentLevel: spaces ~/ 2,
        ),
      );
      i++;
      continue;
    }

    // Ordered list item (1., 2., ١.)
    final olMatch = _orderedListRegex.firstMatch(line);
    if (olMatch != null) {
      flushParagraph();
      final spaces = olMatch.group(1)!.length;
      final number = olMatch.group(2)!;
      final text = olMatch.group(3)!.trim();
      blocks.add(
        _ListItemBlock(
          marker: number,
          text: text,
          indentLevel: spaces ~/ 2,
        ),
      );
      i++;
      continue;
    }

    paragraphLines.add(line);
    i++;
  }

  flushParagraph();
  return blocks;
}

/// Parses inline Markdown syntax into styled [InlineSpan]s.
List<InlineSpan> parseMarkdownInline(
  String text, {
  required TextStyle baseStyle,
  bool isStreaming = false,
}) {
  if (text.isEmpty) return const [];

  final spans = <InlineSpan>[];
  final buffer = StringBuffer();
  var i = 0;

  void flushBuffer() {
    if (buffer.isEmpty) return;
    spans.add(TextSpan(text: buffer.toString(), style: baseStyle));
    buffer.clear();
  }

  bool isWordChar(int index) {
    if (index < 0 || index >= text.length) return false;
    final code = text.codeUnitAt(index);
    return (code >= 48 && code <= 57) || // 0-9
        (code >= 65 && code <= 90) || // A-Z
        (code >= 97 && code <= 122); // a-z
  }

  while (i < text.length) {
    final ch = text[i];

    // Escaped markdown punctuation (\*, \_, \`, \#, \[, \])
    if (ch == '\\' && i + 1 < text.length) {
      final next = text[i + 1];
      if (const {'*', '_', '`', '~', '#', '[', ']', '\\'}.contains(next)) {
        buffer.write(next);
        i += 2;
        continue;
      }
    }

    // Inline code (`code`)
    if (ch == '`') {
      final end = text.indexOf('`', i + 1);
      if (end != -1) {
        flushBuffer();
        final code = text.substring(i + 1, end);
        spans.add(
          TextSpan(
            text: code,
            style: baseStyle.copyWith(
              fontFamily: 'monospace',
              fontSize: (baseStyle.fontSize ?? 13) - 0.5,
              color: ClinicTheme.onPrimaryContainer,
              backgroundColor: const Color(0xFFF1F5F9),
            ),
          ),
        );
        i = end + 1;
        continue;
      }
    }

    // Markdown link: [label](url)
    if (ch == '[') {
      final closeBracket = text.indexOf(']', i + 1);
      if (closeBracket != -1 &&
          closeBracket + 1 < text.length &&
          text[closeBracket + 1] == '(') {
        final closeParen = text.indexOf(')', closeBracket + 2);
        if (closeParen != -1) {
          flushBuffer();
          final label = text.substring(i + 1, closeBracket);
          final linkStyle = baseStyle.copyWith(
            color: ClinicTheme.primary,
            decoration: TextDecoration.underline,
            fontWeight: FontWeight.w600,
          );
          spans.add(
            TextSpan(
              style: linkStyle,
              children: parseMarkdownInline(
                label,
                baseStyle: linkStyle,
                isStreaming: isStreaming,
              ),
            ),
          );
          i = closeParen + 1;
          continue;
        }
      }
    }

    // Bold + Italic (***text*** or ___text___)
    if (text.startsWith('***', i) || text.startsWith('___', i)) {
      final marker = text.substring(i, i + 3);
      final end = text.indexOf(marker, i + 3);
      if (end != -1) {
        flushBuffer();
        final inner = text.substring(i + 3, end);
        final boldItalicStyle = baseStyle.copyWith(
          fontWeight: FontWeight.w700,
          fontStyle: FontStyle.italic,
        );
        spans.add(
          TextSpan(
            style: boldItalicStyle,
            children: parseMarkdownInline(
              inner,
              baseStyle: boldItalicStyle,
              isStreaming: isStreaming,
            ),
          ),
        );
        i = end + 3;
        continue;
      }
    }

    // Bold (**text** or __text__)
    if (text.startsWith('**', i) || text.startsWith('__', i)) {
      final marker = text.substring(i, i + 2);
      final end = text.indexOf(marker, i + 2);
      if (end != -1) {
        flushBuffer();
        final inner = text.substring(i + 2, end);
        final boldStyle = baseStyle.copyWith(fontWeight: FontWeight.w700);
        spans.add(
          TextSpan(
            style: boldStyle,
            children: parseMarkdownInline(
              inner,
              baseStyle: boldStyle,
              isStreaming: isStreaming,
            ),
          ),
        );
        i = end + 2;
        continue;
      } else if (isStreaming) {
        // Hide partial unclosed bold marker while response is still streaming.
        flushBuffer();
        final inner = text.substring(i + 2);
        if (inner.isNotEmpty) {
          final boldStyle = baseStyle.copyWith(fontWeight: FontWeight.w700);
          spans.add(
            TextSpan(
              style: boldStyle,
              children: parseMarkdownInline(
                inner,
                baseStyle: boldStyle,
                isStreaming: true,
              ),
            ),
          );
        }
        i = text.length;
        continue;
      }
    }

    // Strikethrough (~~text~~)
    if (text.startsWith('~~', i)) {
      final end = text.indexOf('~~', i + 2);
      if (end != -1) {
        flushBuffer();
        final inner = text.substring(i + 2, end);
        final strikeStyle = baseStyle.copyWith(
          decoration: TextDecoration.lineThrough,
        );
        spans.add(
          TextSpan(
            style: strikeStyle,
            children: parseMarkdownInline(
              inner,
              baseStyle: strikeStyle,
              isStreaming: isStreaming,
            ),
          ),
        );
        i = end + 2;
        continue;
      }
    }

    // Italic (*text* or _text_), avoiding snake_case underscores inside words
    if ((ch == '*' || (ch == '_' && !isWordChar(i - 1))) &&
        i + 1 < text.length &&
        text[i + 1] != ' ' &&
        text[i + 1] != ch) {
      var searchFrom = i + 1;
      var end = -1;
      while (searchFrom < text.length) {
        final candidate = text.indexOf(ch, searchFrom);
        if (candidate == -1) break;
        final validClose = candidate > i + 1 &&
            text[candidate - 1] != ' ' &&
            !(ch == '_' && isWordChar(candidate + 1));
        if (validClose) {
          end = candidate;
          break;
        }
        searchFrom = candidate + 1;
      }
      if (end != -1) {
        flushBuffer();
        final inner = text.substring(i + 1, end);
        final italicStyle = baseStyle.copyWith(fontStyle: FontStyle.italic);
        spans.add(
          TextSpan(
            style: italicStyle,
            children: parseMarkdownInline(
              inner,
              baseStyle: italicStyle,
              isStreaming: isStreaming,
            ),
          ),
        );
        i = end + 1;
        continue;
      }
    }

    buffer.write(ch);
    i++;
  }

  flushBuffer();
  return spans;
}
