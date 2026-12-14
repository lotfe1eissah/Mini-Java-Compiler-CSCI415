import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Lexer {
    private final String source;
    private int cursor = 0;
    private int line = 1;
    private int column = 1;
    private final SymbolTable symbolTable;
    private final List<String> errorMessages = new ArrayList<>();

    private static final Map<String, TokenType> KEYWORDS = new HashMap<>();
    static {
        KEYWORDS.put("class", TokenType.CLASS);
        KEYWORDS.put("public", TokenType.PUBLIC);
        KEYWORDS.put("static", TokenType.STATIC);
        KEYWORDS.put("void", TokenType.VOID);
        KEYWORDS.put("int", TokenType.INT);
        KEYWORDS.put("float", TokenType.FLOAT);
        KEYWORDS.put("boolean", TokenType.BOOLEAN);
        KEYWORDS.put("char", TokenType.CHAR);
        KEYWORDS.put("String", TokenType.STRING_TYPE);
        KEYWORDS.put("if", TokenType.IF);
        KEYWORDS.put("else", TokenType.ELSE);
        KEYWORDS.put("while", TokenType.WHILE);
        KEYWORDS.put("for", TokenType.FOR);
        KEYWORDS.put("return", TokenType.RETURN);
    }

    public Lexer(String source, SymbolTable symbolTable) {
        this.source = source;
        this.symbolTable = symbolTable;
    }

    public List<String> getErrorMessages() {
        return errorMessages;
    }

    private char peek() {
        return cursor < source.length() ? source.charAt(cursor) : '\0';
    }

    private char peekNext() {
        return (cursor + 1 < source.length()) ? source.charAt(cursor + 1) : '\0';
    }

    private char advance() {
        char ch = source.charAt(cursor++);
        if (ch == '\n') {
            line++;
            column = 1;
        } else {
            column++;
        }
        return ch;
    }

    public Token getNextToken() {
        while (cursor < source.length()) {
            char current = peek();

            if (Character.isWhitespace(current)) {
                advance();
                continue;
            }

            if (current == '/') {
                if (peekNext() == '/') {
                    advance(); 
                    advance();
                    while (cursor < source.length() && peek() != '\n') {
                        advance();
                    }
                    continue;
                } else if (peekNext() == '*') {
                    int startLine = line;
                    int startCol = column;
                    advance(); 
                    advance();
                    boolean closed = false;
                    while (cursor < source.length()) {
                        if (peek() == '*' && peekNext() == '/') {
                            advance(); 
                            advance();
                            closed = true;
                            break;
                        }
                        advance();
                    }
                    if (!closed) {
                        errorMessages.add("Error: unclosed comment starting at line " + startLine + ", column " + startCol + ".");
                    }
                    continue;
                }
            }

            int tokenLine = line;
            int tokenCol = column;

            if (current == '"' || current == '\'') {
                char quote = advance();
                StringBuilder sb = new StringBuilder();
                sb.append(quote);
                boolean closed = false;

                while (cursor < source.length()) {
                    char c = advance();
                    sb.append(c);
                    if (c == quote) {
                        closed = true;
                        break;
                    }
                    if (c == '\n') {
                        break;
                    }
                }

                if (!closed) {
                    errorMessages.add("Error: unclosed string literal starting at line " + tokenLine + ", column " + tokenCol + ".");
                    continue;
                }
                return new Token(TokenType.STRING, sb.toString(), tokenLine, tokenCol);
            }

            if (Character.isDigit(current)) {
                StringBuilder sb = new StringBuilder();
                while (Character.isDigit(peek())) {
                    sb.append(advance());
                }

                if (peek() == '.' && Character.isDigit(peekNext())) {
                    sb.append(advance());
                    while (Character.isDigit(peek())) {
                        sb.append(advance());
                    }
                }

                if (Character.isLetter(peek()) || peek() == '_') {
                    while (Character.isLetterOrDigit(peek()) || peek() == '_') {
                        sb.append(advance());
                    }
                    errorMessages.add("Error: invalid identifier '" + sb.toString() + "' at line " + tokenLine + ", column " + tokenCol + ".");
                    continue;
                }

                return new Token(TokenType.NUMBER, sb.toString(), tokenLine, tokenCol);
            }

            if (Character.isLetter(current) || current == '_') {
                StringBuilder sb = new StringBuilder();
                while (Character.isLetterOrDigit(peek()) || peek() == '_') {
                    sb.append(advance());
                }
                String lexeme = sb.toString();

                if (lexeme.equals("true") || lexeme.equals("false")) {
                    return new Token(TokenType.BOOLEAN_LITERAL, lexeme, tokenLine, tokenCol);
                }

                if (KEYWORDS.containsKey(lexeme)) {
                    return new Token(KEYWORDS.get(lexeme), lexeme, tokenLine, tokenCol);
                }

                symbolTable.insert(lexeme, tokenLine, tokenCol);
                return new Token(TokenType.IDENTIFIER, lexeme, tokenLine, tokenCol);
            }

            switch (current) {
                case '(': advance(); return new Token(TokenType.LPAR, "(", tokenLine, tokenCol);
                case ')': advance(); return new Token(TokenType.RPAR, ")", tokenLine, tokenCol);
                case '{': advance(); return new Token(TokenType.LCUR, "{", tokenLine, tokenCol);
                case '}': advance(); return new Token(TokenType.RCUR, "}", tokenLine, tokenCol);
                case '[': advance(); return new Token(TokenType.LSQU, "[", tokenLine, tokenCol);
                case ']': advance(); return new Token(TokenType.RSQU, "]", tokenLine, tokenCol);
                case ';': advance(); return new Token(TokenType.SEMICOLON, ";", tokenLine, tokenCol);
                case ',': advance(); return new Token(TokenType.COMMA, ",", tokenLine, tokenCol);
                case '.': advance(); return new Token(TokenType.DOT, ".", tokenLine, tokenCol);

                case '+': advance(); return new Token(TokenType.MATHOP, "+", tokenLine, tokenCol);
                case '-': advance(); return new Token(TokenType.MATHOP, "-", tokenLine, tokenCol);
                case '*': advance(); return new Token(TokenType.MATHOP, "*", tokenLine, tokenCol);
                case '/': advance(); return new Token(TokenType.MATHOP, "/", tokenLine, tokenCol);
                case '%': advance(); return new Token(TokenType.MATHOP, "%", tokenLine, tokenCol);

                case '=':
                    advance();
                    if (peek() == '=') {
                        advance();
                        return new Token(TokenType.LOGOP, "==", tokenLine, tokenCol);
                    }
                    return new Token(TokenType.ASSIGN, "=", tokenLine, tokenCol);

                case '!':
                    advance();
                    if (peek() == '=') {
                        advance();
                        return new Token(TokenType.LOGOP, "!=", tokenLine, tokenCol);
                    }
                    return new Token(TokenType.LOGOP, "!", tokenLine, tokenCol);

                case '<':
                    advance();
                    if (peek() == '=') {
                        advance();
                        return new Token(TokenType.LOGOP, "<=", tokenLine, tokenCol);
                    }
                    return new Token(TokenType.LOGOP, "<", tokenLine, tokenCol);

                case '>':
                    advance();
                    if (peek() == '=') {
                        advance();
                        return new Token(TokenType.LOGOP, ">=", tokenLine, tokenCol);
                    }
                    return new Token(TokenType.LOGOP, ">", tokenLine, tokenCol);

                default:
                    char badChar = advance();
                    errorMessages.add("Error: invalid character '" + badChar + "' at line " + tokenLine + ", column " + tokenCol + ".");
                    break;
            }
        }

        return new Token(TokenType.EOF, "", line, column);
    }
}