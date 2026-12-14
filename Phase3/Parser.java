import java.util.ArrayList;
import java.util.List;

public class Parser {
    private final Lexer lexer;
    private final List<Token> tokenBuffer = new ArrayList<>();
    private int pos = 0;
    private final List<String> syntaxErrors = new ArrayList<>();
    private final ExpressionParser expressionParser;

    public Parser(Lexer lexer) {
        this.lexer = lexer;
        this.expressionParser = new ExpressionParser(this);
    }

    public List<String> getSyntaxErrors() {
        return syntaxErrors;
    }

    public boolean hasErrors() {
        return !syntaxErrors.isEmpty();
    }

    public Token peek() {
        return peek(0);
    }

    public Token peek(int offset) {
        while (pos + offset >= tokenBuffer.size()) {
            Token next = lexer.getNextToken();
            tokenBuffer.add(next);
            if (next.getType() == TokenType.EOF) {
                break;
            }
        }
        int idx = Math.min(pos + offset, tokenBuffer.size() - 1);
        return tokenBuffer.get(idx);
    }

    public Token advance() {
        Token current = peek();
        if (current.getType() != TokenType.EOF) {
            pos++;
        }
        return current;
    }

    public boolean check(TokenType type) {
        return peek().getType() == type;
    }

    public boolean match(TokenType type) {
        if (check(type)) {
            advance();
            return true;
        }
        return false;
    }

    public void reportError(String expected, Token foundToken) {
        String found = (foundToken.getType() == TokenType.EOF) ? "EOF" : foundToken.getLexeme();
        String msg = "Syntax Error: Expected '" + expected + "' at line " + foundToken.getLine()
                + ", column " + foundToken.getColumn() + ", but found '" + found + "'.";
        syntaxErrors.add(msg);
    }

    public Token expect(TokenType expectedType, String expectedDisplay) {
        Token current = peek();
        if (current.getType() == expectedType) {
            return advance();
        }
        reportError(expectedDisplay, current);
        if (expectedType == TokenType.SEMICOLON) {
            synchronizeStatement();
        }
        return null;
    }

    public boolean isBaseType(Token t) {
        switch (t.getType()) {
            case INT:
            case FLOAT:
            case BOOLEAN:
            case CHAR:
            case STRING_TYPE:
                return true;
            default:
                return false;
        }
    }

    public boolean isExpressionDelimiter(Token t) {
        switch (t.getType()) {
            case SEMICOLON:
            case RPAR:
            case RCUR:
            case RSQU:
            case COMMA:
            case EOF:
                return true;
            default:
                return false;
        }
    }

    public boolean isSynchronizingToken(Token t) {
        switch (t.getType()) {
            case SEMICOLON:
            case LCUR:
            case RCUR:
            case IF:
            case ELSE:
            case WHILE:
            case FOR:
            case RETURN:
            case INT:
            case FLOAT:
            case BOOLEAN:
            case CHAR:
            case STRING_TYPE:
            case VOID:
            case PUBLIC:
            case STATIC:
            case CLASS:
            case EOF:
                return true;
            default:
                return false;
        }
    }

    private void synchronizeStatement() {
        while (!check(TokenType.EOF)) {
            if (check(TokenType.SEMICOLON)) {
                advance(); // Consume ';' to move to the next statement
                return;
            }
            if (isSynchronizingToken(peek())) {
                return;
            }
            advance();
        }
    }

    private void synchronizeMember() {
        while (!check(TokenType.EOF)) {
            TokenType type = peek().getType();
            if (type == TokenType.RCUR || type == TokenType.PUBLIC || type == TokenType.STATIC ||
                type == TokenType.VOID || isBaseType(peek()) || type == TokenType.CLASS) {
                return;
            }
            if (type == TokenType.SEMICOLON) {
                advance();
                return;
            }
            advance();
        }
    }

    // Program -> ClassDecl+ EOF
    public ParseTreeNode parseProgram() {
        ParseTreeNode programNode = new ParseTreeNode("Program");
        if (check(TokenType.EOF)) {
            reportError("class", peek());
            return programNode;
        }

        while (!check(TokenType.EOF)) {
            if (check(TokenType.CLASS) || (check(TokenType.PUBLIC) && peek(1).getType() == TokenType.CLASS)) {
                programNode.addChild(parseClassDecl());
            } else {
                reportError("class", peek());
                advance();
                while (!check(TokenType.EOF) && !check(TokenType.CLASS) &&
                       !(check(TokenType.PUBLIC) && peek(1).getType() == TokenType.CLASS)) {
                    advance();
                }
            }
        }
        return programNode;
    }

    // ClassDecl -> [public] class IDENTIFIER { MemberList }
    private ParseTreeNode parseClassDecl() {
        ParseTreeNode classNode = new ParseTreeNode("ClassDecl");
        if (check(TokenType.PUBLIC)) {
            classNode.addChild(new ParseTreeNode("PUBLIC", advance()));
        }
        Token classTok = expect(TokenType.CLASS, "class");
        if (classTok != null) {
            classNode.addChild(new ParseTreeNode("CLASS", classTok));
        }

        Token className = expect(TokenType.IDENTIFIER, "class identifier");
        if (className != null) {
            classNode.addChild(new ParseTreeNode("IDENTIFIER", className));
        }

        Token lcur = expect(TokenType.LCUR, "{");
        if (lcur != null) {
            classNode.addChild(new ParseTreeNode("LCUR", lcur));
        } else {
            // Recover to '{' if garbage tokens precede the class body
            while (!check(TokenType.EOF) && !check(TokenType.LCUR) && !check(TokenType.RCUR) &&
                   !check(TokenType.PUBLIC) && !check(TokenType.STATIC) &&
                   !check(TokenType.VOID) && !isBaseType(peek()) && !check(TokenType.CLASS)) {
                advance();
            }
            if (check(TokenType.LCUR)) {
                classNode.addChild(new ParseTreeNode("LCUR", advance()));
            }
        }

        classNode.addChild(parseMemberList());

        Token rcur = expect(TokenType.RCUR, "}");
        if (rcur != null) {
            classNode.addChild(new ParseTreeNode("RCUR", rcur));
        }
        return classNode;
    }

    // MemberList -> (MethodDecl | FieldDecl)*
    private ParseTreeNode parseMemberList() {
        ParseTreeNode memberList = new ParseTreeNode("MemberList");
        while (!check(TokenType.RCUR) && !check(TokenType.EOF)) {
            if (check(TokenType.CLASS)) {
                // Missing '}' before next class declaration
                break;
            }
            if (isMethodDeclLookahead()) {
                memberList.addChild(parseMethodDecl());
            } else if (isMemberStart()) {
                memberList.addChild(parseFieldDecl());
            } else {
                reportError("member declaration", peek());
                advance();
                synchronizeMember();
            }
        }
        return memberList;
    }

    private boolean isTypeAt(int offset) {
        Token t = peek(offset);
        if (isBaseType(t)) {
            return true;
        }
        if (t.getType() == TokenType.IDENTIFIER) {
            Token next = peek(offset + 1);
            if (next.getType() == TokenType.IDENTIFIER) {
                return true;
            }
            if (next.getType() == TokenType.LSQU &&
                peek(offset + 2).getType() == TokenType.RSQU &&
                peek(offset + 3).getType() == TokenType.IDENTIFIER) {
                return true;
            }
        }
        return false;
    }

    private boolean isMemberStart() {
        Token t = peek();
        if (t.getType() == TokenType.PUBLIC || t.getType() == TokenType.STATIC ||
            t.getType() == TokenType.VOID || isBaseType(t)) {
            return true;
        }
        int k = 0;
        if (peek(k).getType() == TokenType.PUBLIC) k++;
        if (peek(k).getType() == TokenType.STATIC) k++;
        return isTypeAt(k);
    }

    private boolean isMethodDeclLookahead() {
        int k = 0;
        if (peek(k).getType() == TokenType.PUBLIC) k++;
        if (peek(k).getType() == TokenType.STATIC) k++;
        if (peek(k).getType() == TokenType.VOID) {
            return true;
        }
        if (!isTypeAt(k)) {
            return false;
        }
        k++;
        if (peek(k).getType() == TokenType.LSQU && peek(k + 1).getType() == TokenType.RSQU) {
            k += 2;
        }
        // MethodName (IDENTIFIER or MAIN) followed by '('
        Token nameTok = peek(k);
        if (isMethodNameToken(nameTok) && peek(k + 1).getType() == TokenType.LPAR) {
            return true;
        }
        return false;
    }

    private boolean isMethodNameToken(Token t) {
        return t.getType() == TokenType.IDENTIFIER || t.getType().name().equals("MAIN");
    }

    // FieldDecl -> [public] [static] Type IDENTIFIER [ = Expression ] ;
    private ParseTreeNode parseFieldDecl() {
        ParseTreeNode fieldNode = new ParseTreeNode("FieldDecl");
        if (check(TokenType.PUBLIC)) {
            fieldNode.addChild(new ParseTreeNode("PUBLIC", advance()));
        }
        if (check(TokenType.STATIC)) {
            fieldNode.addChild(new ParseTreeNode("STATIC", advance()));
        }
        fieldNode.addChild(parseType());
        Token idTok = expect(TokenType.IDENTIFIER, "field identifier");
        if (idTok != null) {
            fieldNode.addChild(new ParseTreeNode("IDENTIFIER", idTok));
        }
        if (check(TokenType.ASSIGN)) {
            fieldNode.addChild(new ParseTreeNode("ASSIGN", advance()));
            fieldNode.addChild(expressionParser.parseExpression());
        }
        Token semi = expect(TokenType.SEMICOLON, ";");
        if (semi != null) {
            fieldNode.addChild(new ParseTreeNode("SEMICOLON", semi));
        }
        return fieldNode;
    }

    // MethodDecl -> [public] [static] ReturnType MethodName ( ParamList ) Block
    private ParseTreeNode parseMethodDecl() {
        ParseTreeNode methodNode = new ParseTreeNode("MethodDecl");
        if (check(TokenType.PUBLIC)) {
            methodNode.addChild(new ParseTreeNode("PUBLIC", advance()));
        }
        if (check(TokenType.STATIC)) {
            methodNode.addChild(new ParseTreeNode("STATIC", advance()));
        }
        methodNode.addChild(parseReturnType());
        methodNode.addChild(parseMethodName());

        Token lpar = expect(TokenType.LPAR, "(");
        if (lpar != null) {
            methodNode.addChild(new ParseTreeNode("LPAR", lpar));
        }

        methodNode.addChild(parseParamList());

        Token rpar = expect(TokenType.RPAR, ")");
        if (rpar != null) {
            methodNode.addChild(new ParseTreeNode("RPAR", rpar));
        } else if (!check(TokenType.LCUR)) {
            while (!check(TokenType.EOF) && !check(TokenType.LCUR) && !check(TokenType.RCUR) &&
                   !check(TokenType.RPAR)) {
                advance();
            }
            if (check(TokenType.RPAR)) {
                methodNode.addChild(new ParseTreeNode("RPAR", advance()));
            }
        }

        methodNode.addChild(parseBlock());
        return methodNode;
    }

    // MethodName -> IDENTIFIER | MAIN
    private ParseTreeNode parseMethodName() {
        Token t = peek();
        if (isMethodNameToken(t)) {
            return new ParseTreeNode("MethodName", advance());
        }
        reportError("method name", t);
        return new ParseTreeNode("MethodName");
    }

    // ReturnType -> VOID | Type
    private ParseTreeNode parseReturnType() {
        ParseTreeNode retType = new ParseTreeNode("ReturnType");
        if (check(TokenType.VOID)) {
            retType.addChild(new ParseTreeNode("VOID", advance()));
        } else {
            retType.addChild(parseType());
        }
        return retType;
    }

    // Type -> (BaseType | IDENTIFIER) ( '[' ']' )?
    private ParseTreeNode parseType() {
        ParseTreeNode typeNode = new ParseTreeNode("Type");
        if (isBaseType(peek()) || peek().getType() == TokenType.IDENTIFIER) {
            Token base = advance();
            typeNode.addChild(new ParseTreeNode(base.getType().name(), base));
            if (check(TokenType.LSQU)) {
                Token lsqu = advance();
                Token rsqu = expect(TokenType.RSQU, "]");
                typeNode.addChild(new ParseTreeNode("LSQU", lsqu));
                if (rsqu != null) {
                    typeNode.addChild(new ParseTreeNode("RSQU", rsqu));
                }
            }
        } else {
            reportError("type", peek());
        }
        return typeNode;
    }

    // ParamList -> [ Param ( , Param )* ]
    private ParseTreeNode parseParamList() {
        ParseTreeNode paramList = new ParseTreeNode("ParamList");
        if (isTypeAt(0)) {
            paramList.addChild(parseParam());
            while (check(TokenType.COMMA)) {
                paramList.addChild(new ParseTreeNode("COMMA", advance()));
                if (isTypeAt(0)) {
                    paramList.addChild(parseParam());
                } else {
                    reportError("parameter type", peek());
                    break;
                }
            }
        }
        return paramList;
    }

    private ParseTreeNode parseParam() {
        ParseTreeNode param = new ParseTreeNode("Param");
        param.addChild(parseType());
        Token id = expect(TokenType.IDENTIFIER, "parameter identifier");
        if (id != null) {
            param.addChild(new ParseTreeNode("IDENTIFIER", id));
        }
        return param;
    }

    // Block -> { StmtList }
    private ParseTreeNode parseBlock() {
        ParseTreeNode block = new ParseTreeNode("Block");
        Token lcur = expect(TokenType.LCUR, "{");
        if (lcur != null) {
            block.addChild(new ParseTreeNode("LCUR", lcur));
        }
        block.addChild(parseStmtList());
        Token rcur = expect(TokenType.RCUR, "}");
        if (rcur != null) {
            block.addChild(new ParseTreeNode("RCUR", rcur));
        }
        return block;
    }

    // StmtList -> Statement*
    private ParseTreeNode parseStmtList() {
        ParseTreeNode stmtList = new ParseTreeNode("StmtList");
        while (!check(TokenType.RCUR) && !check(TokenType.EOF)) {
            if (check(TokenType.CLASS)) {
                // Missing '}' before next class
                break;
            }
            int beforePos = pos;
            ParseTreeNode stmt = parseStatement();
            if (stmt != null) {
                stmtList.addChild(stmt);
            }
            if (pos == beforePos && !check(TokenType.RCUR) && !check(TokenType.EOF)) {
                advance();
            }
        }
        return stmtList;
    }

    // Statement -> VarDecl | AssignStmt | ExprStmt | ReturnStmt | IfStmt | WhileStmt | ForStmt | Block
    private ParseTreeNode parseStatement() {
        Token t = peek();
        if (isTypeAt(0)) {
            return parseVarDecl(true);
        }
        switch (t.getType()) {
            case IF:
                return parseIfStmt();
            case WHILE:
                return parseWhileStmt();
            case FOR:
                return parseForStmt();
            case RETURN:
                return parseReturnStmt();
            case LCUR:
                return parseBlock();
            case IDENTIFIER:
                if (isAssignmentLookahead()) {
                    return parseAssignStmt(true);
                }
                return parseExprStmt();
            case NUMBER:
            case STRING:
            case BOOLEAN_LITERAL:
            case LPAR:
            case MATHOP:
            case LOGOP:
                return parseExprStmt();
            default:
                reportError("statement", t);
                advance();
                synchronizeStatement();
                return null;
        }
    }

    // VarDecl -> Type IDENTIFIER [ = Expression ] ;
    private ParseTreeNode parseVarDecl(boolean requireSemi) {
        ParseTreeNode varDecl = new ParseTreeNode("VarDecl");
        varDecl.addChild(parseType());
        Token id = expect(TokenType.IDENTIFIER, "variable identifier");
        if (id != null) {
            varDecl.addChild(new ParseTreeNode("IDENTIFIER", id));
        }
        if (check(TokenType.ASSIGN)) {
            varDecl.addChild(new ParseTreeNode("ASSIGN", advance()));
            varDecl.addChild(expressionParser.parseExpression());
        }
        if (requireSemi) {
            Token semi = expect(TokenType.SEMICOLON, ";");
            if (semi != null) {
                varDecl.addChild(new ParseTreeNode("SEMICOLON", semi));
            }
        }
        return varDecl;
    }

    private boolean isAssignmentLookahead() {
        int k = 0;
        if (peek(k).getType() != TokenType.IDENTIFIER) {
            return false;
        }
        k++;
        while (true) {
            if (peek(k).getType() == TokenType.LSQU) {
                k++;
                int depth = 1;
                while (depth > 0) {
                    TokenType tt = peek(k).getType();
                    if (tt == TokenType.EOF || tt == TokenType.SEMICOLON || tt == TokenType.RCUR) {
                        return false;
                    }
                    if (tt == TokenType.LSQU) depth++;
                    else if (tt == TokenType.RSQU) depth--;
                    k++;
                }
            } else if (peek(k).getType() == TokenType.DOT && peek(k + 1).getType() == TokenType.IDENTIFIER) {
                k += 2;
            } else {
                break;
            }
        }
        return peek(k).getType() == TokenType.ASSIGN;
    }

    // AssignStmt -> LValue = Expression ;
    private ParseTreeNode parseAssignStmt(boolean requireSemi) {
        ParseTreeNode assignStmt = new ParseTreeNode("AssignStmt");
        assignStmt.addChild(parseLValue());
        Token assign = expect(TokenType.ASSIGN, "=");
        if (assign != null) {
            assignStmt.addChild(new ParseTreeNode("ASSIGN", assign));
        }
        assignStmt.addChild(expressionParser.parseExpression());
        if (requireSemi) {
            Token semi = expect(TokenType.SEMICOLON, ";");
            if (semi != null) {
                assignStmt.addChild(new ParseTreeNode("SEMICOLON", semi));
            }
        }
        return assignStmt;
    }

    private ParseTreeNode parseLValue() {
        ParseTreeNode lval = new ParseTreeNode("LValue");
        Token id = expect(TokenType.IDENTIFIER, "identifier");
        if (id != null) {
            lval.addChild(new ParseTreeNode("IDENTIFIER", id));
        }
        while (check(TokenType.LSQU) || check(TokenType.DOT)) {
            if (check(TokenType.LSQU)) {
                Token lsqu = advance();
                ParseTreeNode indexExpr = expressionParser.parseExpression();
                Token rsqu = expect(TokenType.RSQU, "]");
                ParseTreeNode suffix = new ParseTreeNode("ArrayAccess");
                suffix.addChild(new ParseTreeNode("LSQU", lsqu));
                suffix.addChild(indexExpr);
                if (rsqu != null) {
                    suffix.addChild(new ParseTreeNode("RSQU", rsqu));
                }
                lval.addChild(suffix);
            } else {
                Token dot = advance();
                Token member = expect(TokenType.IDENTIFIER, "identifier");
                ParseTreeNode suffix = new ParseTreeNode("MemberAccess");
                suffix.addChild(new ParseTreeNode("DOT", dot));
                if (member != null) {
                    suffix.addChild(new ParseTreeNode("IDENTIFIER", member));
                }
                lval.addChild(suffix);
            }
        }
        return lval;
    }

    // ExprStmt -> Expression ;
    private ParseTreeNode parseExprStmt() {
        ParseTreeNode exprStmt = new ParseTreeNode("ExprStmt");
        exprStmt.addChild(expressionParser.parseExpression());
        Token semi = expect(TokenType.SEMICOLON, ";");
        if (semi != null) {
            exprStmt.addChild(new ParseTreeNode("SEMICOLON", semi));
        }
        return exprStmt;
    }

    // ReturnStmt -> return [ Expression ] ;
    private ParseTreeNode parseReturnStmt() {
        ParseTreeNode retStmt = new ParseTreeNode("ReturnStmt");
        Token retTok = advance();
        retStmt.addChild(new ParseTreeNode("RETURN", retTok));
        if (!check(TokenType.SEMICOLON) && !check(TokenType.RCUR) && !check(TokenType.EOF)) {
            retStmt.addChild(expressionParser.parseExpression());
        }
        Token semi = expect(TokenType.SEMICOLON, ";");
        if (semi != null) {
            retStmt.addChild(new ParseTreeNode("SEMICOLON", semi));
        }
        return retStmt;
    }

    // IfStmt -> if ( Expression ) StatementOrBlock [ else StatementOrBlock ]
    // Dangling-else is resolved by greedily binding 'else' to the innermost 'if'.
    private ParseTreeNode parseIfStmt() {
        ParseTreeNode ifStmt = new ParseTreeNode("IfStmt");
        ifStmt.addChild(new ParseTreeNode("IF", advance()));

        Token lpar = expect(TokenType.LPAR, "(");
        if (lpar != null) {
            ifStmt.addChild(new ParseTreeNode("LPAR", lpar));
        }
        ifStmt.addChild(expressionParser.parseExpression());
        Token rpar = expect(TokenType.RPAR, ")");
        if (rpar != null) {
            ifStmt.addChild(new ParseTreeNode("RPAR", rpar));
        }

        ifStmt.addChild(parseBlockOrStatement());

        if (check(TokenType.ELSE)) {
            ifStmt.addChild(new ParseTreeNode("ELSE", advance()));
            ifStmt.addChild(parseBlockOrStatement());
        }
        return ifStmt;
    }

    // WhileStmt -> while ( Expression ) StatementOrBlock
    private ParseTreeNode parseWhileStmt() {
        ParseTreeNode whileStmt = new ParseTreeNode("WhileStmt");
        whileStmt.addChild(new ParseTreeNode("WHILE", advance()));

        Token lpar = expect(TokenType.LPAR, "(");
        if (lpar != null) {
            whileStmt.addChild(new ParseTreeNode("LPAR", lpar));
        }
        whileStmt.addChild(expressionParser.parseExpression());
        Token rpar = expect(TokenType.RPAR, ")");
        if (rpar != null) {
            whileStmt.addChild(new ParseTreeNode("RPAR", rpar));
        }

        whileStmt.addChild(parseBlockOrStatement());
        return whileStmt;
    }

    // ForStmt -> for ( ForInit ; [ Expression ] ; [ ForUpdate ] ) StatementOrBlock
    private ParseTreeNode parseForStmt() {
        ParseTreeNode forStmt = new ParseTreeNode("ForStmt");
        forStmt.addChild(new ParseTreeNode("FOR", advance()));

        Token lpar = expect(TokenType.LPAR, "(");
        if (lpar != null) {
            forStmt.addChild(new ParseTreeNode("LPAR", lpar));
        }

        // ForInit
        ParseTreeNode forInit = new ParseTreeNode("ForInit");
        if (!check(TokenType.SEMICOLON)) {
            if (isTypeAt(0)) {
                forInit.addChild(parseVarDecl(false));
            } else if (isAssignmentLookahead()) {
                forInit.addChild(parseAssignStmt(false));
            } else {
                forInit.addChild(expressionParser.parseExpression());
            }
        }
        forStmt.addChild(forInit);
        Token semi1 = expect(TokenType.SEMICOLON, ";");
        if (semi1 != null) {
            forStmt.addChild(new ParseTreeNode("SEMICOLON", semi1));
        }

        // ForCond
        ParseTreeNode forCond = new ParseTreeNode("ForCond");
        if (!check(TokenType.SEMICOLON) && !check(TokenType.RPAR) && !check(TokenType.EOF)) {
            forCond.addChild(expressionParser.parseExpression());
        }
        forStmt.addChild(forCond);
        Token semi2 = expect(TokenType.SEMICOLON, ";");
        if (semi2 != null) {
            forStmt.addChild(new ParseTreeNode("SEMICOLON", semi2));
        }

        // ForUpdate
        ParseTreeNode forUpdate = new ParseTreeNode("ForUpdate");
        if (!check(TokenType.RPAR) && !check(TokenType.LCUR) && !check(TokenType.EOF)) {
            if (isAssignmentLookahead()) {
                forUpdate.addChild(parseAssignStmt(false));
            } else {
                forUpdate.addChild(expressionParser.parseExpression());
            }
        }
        forStmt.addChild(forUpdate);

        Token rpar = expect(TokenType.RPAR, ")");
        if (rpar != null) {
            forStmt.addChild(new ParseTreeNode("RPAR", rpar));
        }

        forStmt.addChild(parseBlockOrStatement());
        return forStmt;
    }

    private ParseTreeNode parseBlockOrStatement() {
        if (check(TokenType.LCUR)) {
            return parseBlock();
        }
        return parseStatement();
    }
}
