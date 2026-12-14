public class ExpressionParser {
    private final Parser parser;

    public ExpressionParser(Parser parser) {
        this.parser = parser;
    }

    public ParseTreeNode parseExpression() {
        ParseTreeNode exprNode = new ParseTreeNode("Expression");
        exprNode.addChild(parseLogicalExpr());
        return exprNode;
    }

    // Logical / Comparison: AdditiveExpr ( LOGOP AdditiveExpr )*
    // Binary LOGOP operators: ==, !=, <, >, <=, >= (excludes unary '!')
    private ParseTreeNode parseLogicalExpr() {
        ParseTreeNode left = parseAdditiveExpr();
        while (isBinaryLogOp(parser.peek())) {
            Token op = parser.advance();
            ParseTreeNode right = parseAdditiveExpr();
            ParseTreeNode node = new ParseTreeNode("LogicalExpr");
            node.addChild(left);
            node.addChild(new ParseTreeNode("LOGOP", op));
            node.addChild(right);
            left = node;
        }
        return left;
    }

    // Additive: MultiplicativeExpr ( ('+' | '-') MultiplicativeExpr )*
    private ParseTreeNode parseAdditiveExpr() {
        ParseTreeNode left = parseMultiplicativeExpr();
        while (parser.check(TokenType.MATHOP) &&
               (parser.peek().getLexeme().equals("+") || parser.peek().getLexeme().equals("-"))) {
            Token op = parser.advance();
            ParseTreeNode right = parseMultiplicativeExpr();
            ParseTreeNode node = new ParseTreeNode("AdditiveExpr");
            node.addChild(left);
            node.addChild(new ParseTreeNode("MATHOP", op));
            node.addChild(right);
            left = node;
        }
        return left;
    }

    // Multiplicative: UnaryExpr ( ('*' | '/' | '%') UnaryExpr )*
    private ParseTreeNode parseMultiplicativeExpr() {
        ParseTreeNode left = parseUnaryExpr();
        while (parser.check(TokenType.MATHOP) &&
               (parser.peek().getLexeme().equals("*") ||
                parser.peek().getLexeme().equals("/") ||
                parser.peek().getLexeme().equals("%"))) {
            Token op = parser.advance();
            ParseTreeNode right = parseUnaryExpr();
            ParseTreeNode node = new ParseTreeNode("MultiplicativeExpr");
            node.addChild(left);
            node.addChild(new ParseTreeNode("MATHOP", op));
            node.addChild(right);
            left = node;
        }
        return left;
    }

    // Unary: ('!' | '-') UnaryExpr | PostfixExpr
    private ParseTreeNode parseUnaryExpr() {
        Token t = parser.peek();
        if ((t.getType() == TokenType.LOGOP && t.getLexeme().equals("!")) ||
            (t.getType() == TokenType.MATHOP && t.getLexeme().equals("-"))) {
            Token op = parser.advance();
            ParseTreeNode unaryNode = new ParseTreeNode("UnaryExpr");
            unaryNode.addChild(new ParseTreeNode(op.getType().name(), op));
            unaryNode.addChild(parseUnaryExpr());
            return unaryNode;
        }
        return parsePostfixExpr();
    }

    // Postfix: PrimaryExpr ( '[' Expression ']' | '(' ArgList? ')' | '.' IDENTIFIER ( '(' ArgList? ')' )? )*
    private ParseTreeNode parsePostfixExpr() {
        ParseTreeNode expr = parsePrimaryExpr();

        while (true) {
            if (parser.check(TokenType.LSQU)) {
                Token lsqu = parser.advance();
                ParseTreeNode indexExpr = parseExpression();
                Token rsqu = parser.expect(TokenType.RSQU, "]");
                ParseTreeNode arrayNode = new ParseTreeNode("ArrayAccess");
                arrayNode.addChild(expr);
                arrayNode.addChild(new ParseTreeNode("LSQU", lsqu));
                arrayNode.addChild(indexExpr);
                if (rsqu != null) {
                    arrayNode.addChild(new ParseTreeNode("RSQU", rsqu));
                }
                expr = arrayNode;
            } else if (parser.check(TokenType.LPAR)) {
                Token lpar = parser.advance();
                ParseTreeNode argList = parseArgList();
                Token rpar = parser.expect(TokenType.RPAR, ")");
                ParseTreeNode callNode = new ParseTreeNode("MethodCall");
                callNode.addChild(expr);
                callNode.addChild(new ParseTreeNode("LPAR", lpar));
                callNode.addChild(argList);
                if (rpar != null) {
                    callNode.addChild(new ParseTreeNode("RPAR", rpar));
                }
                expr = callNode;
            } else if (parser.check(TokenType.DOT)) {
                Token dot = parser.advance();
                Token member = parser.expect(TokenType.IDENTIFIER, "identifier");
                if (parser.check(TokenType.LPAR)) {
                    Token lpar = parser.advance();
                    ParseTreeNode argList = parseArgList();
                    Token rpar = parser.expect(TokenType.RPAR, ")");
                    ParseTreeNode callNode = new ParseTreeNode("MethodCall");
                    callNode.addChild(expr);
                    callNode.addChild(new ParseTreeNode("DOT", dot));
                    if (member != null) {
                        callNode.addChild(new ParseTreeNode("MethodName", member));
                    }
                    callNode.addChild(new ParseTreeNode("LPAR", lpar));
                    callNode.addChild(argList);
                    if (rpar != null) {
                        callNode.addChild(new ParseTreeNode("RPAR", rpar));
                    }
                    expr = callNode;
                } else {
                    ParseTreeNode accessNode = new ParseTreeNode("MemberAccess");
                    accessNode.addChild(expr);
                    accessNode.addChild(new ParseTreeNode("DOT", dot));
                    if (member != null) {
                        accessNode.addChild(new ParseTreeNode("IDENTIFIER", member));
                    }
                    expr = accessNode;
                }
            } else {
                break;
            }
        }
        return expr;
    }

    private ParseTreeNode parseArgList() {
        ParseTreeNode argList = new ParseTreeNode("ArgList");
        if (!parser.check(TokenType.RPAR) && !parser.check(TokenType.EOF)) {
            argList.addChild(parseExpression());
            while (parser.check(TokenType.COMMA)) {
                Token comma = parser.advance();
                argList.addChild(new ParseTreeNode("COMMA", comma));
                argList.addChild(parseExpression());
            }
        }
        return argList;
    }

    // Primary: NUMBER | STRING | BOOLEAN_LITERAL | IDENTIFIER | '(' Expression ')' | 'new' BaseType '[' Expression ']'
    private ParseTreeNode parsePrimaryExpr() {
        Token t = parser.peek();
        switch (t.getType()) {
            case NUMBER:
            case STRING:
            case BOOLEAN_LITERAL: {
                Token lit = parser.advance();
                ParseTreeNode primary = new ParseTreeNode("PrimaryExpr");
                primary.addChild(new ParseTreeNode(lit.getType().name(), lit));
                return primary;
            }
            case IDENTIFIER: {
                if (t.getLexeme().equals("new")) {
                    if (parser.isBaseType(parser.peek(1)) ||
                        (parser.peek(1).getType() == TokenType.IDENTIFIER && parser.peek(2).getType() == TokenType.LSQU)) {
                        Token newTok = parser.advance();
                        Token typeTok = parser.advance();
                        Token lsqu = parser.expect(TokenType.LSQU, "[");
                        ParseTreeNode sizeExpr = parseExpression();
                        Token rsqu = parser.expect(TokenType.RSQU, "]");

                        ParseTreeNode arrayCreate = new ParseTreeNode("ArrayCreation");
                        arrayCreate.addChild(new ParseTreeNode("NEW", newTok));
                        arrayCreate.addChild(new ParseTreeNode("Type", typeTok));
                        if (lsqu != null) arrayCreate.addChild(new ParseTreeNode("LSQU", lsqu));
                        arrayCreate.addChild(sizeExpr);
                        if (rsqu != null) arrayCreate.addChild(new ParseTreeNode("RSQU", rsqu));
                        return arrayCreate;
                    }
                    if (parser.peek(1).getType() == TokenType.IDENTIFIER && parser.peek(2).getType() == TokenType.LPAR) {
                        Token newTok = parser.advance();
                        Token classTok = parser.advance();
                        Token lpar = parser.advance();
                        ParseTreeNode argList = parseArgList();
                        Token rpar = parser.expect(TokenType.RPAR, ")");

                        ParseTreeNode objCreate = new ParseTreeNode("ObjectCreation");
                        objCreate.addChild(new ParseTreeNode("NEW", newTok));
                        objCreate.addChild(new ParseTreeNode("IDENTIFIER", classTok));
                        objCreate.addChild(new ParseTreeNode("LPAR", lpar));
                        objCreate.addChild(argList);
                        if (rpar != null) objCreate.addChild(new ParseTreeNode("RPAR", rpar));
                        return objCreate;
                    }
                }
                Token id = parser.advance();
                ParseTreeNode primary = new ParseTreeNode("PrimaryExpr");
                primary.addChild(new ParseTreeNode("IDENTIFIER", id));
                return primary;
            }
            case LPAR: {
                Token lpar = parser.advance();
                ParseTreeNode inner = parseExpression();
                Token rpar = parser.expect(TokenType.RPAR, ")");
                ParseTreeNode parenNode = new ParseTreeNode("ParenExpr");
                parenNode.addChild(new ParseTreeNode("LPAR", lpar));
                parenNode.addChild(inner);
                if (rpar != null) {
                    parenNode.addChild(new ParseTreeNode("RPAR", rpar));
                }
                return parenNode;
            }
            default: {
                parser.reportError("expression", t);
                if (!parser.isExpressionDelimiter(t) && !parser.isSynchronizingToken(t)) {
                    parser.advance();
                }
                return new ParseTreeNode("ErrorExpr", t);
            }
        }
    }

    private boolean isBinaryLogOp(Token t) {
        return t.getType() == TokenType.LOGOP && !t.getLexeme().equals("!");
    }
}
