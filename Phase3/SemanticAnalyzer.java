import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class SemanticAnalyzer {
    private final ScopedSymbolTable globalScope;
    private final Map<String, ScopedSymbolTable> classScopes = new HashMap<>();
    private final Map<ParseTreeNode, ScopedSymbolTable> methodScopes = new IdentityHashMap<>();
    private final Map<ParseTreeNode, SymbolEntry> methodEntries = new IdentityHashMap<>();
    private final List<String> semanticErrors = new ArrayList<>();

    private ScopedSymbolTable currentScope;
    private SymbolEntry currentMethod;
    private String currentClassName;
    private int blockCounter = 0;

    public SemanticAnalyzer() {
        this.globalScope = new ScopedSymbolTable("Global", "Global", null);
        this.currentScope = globalScope;
    }

    public ScopedSymbolTable getGlobalScope() {
        return globalScope;
    }

    public List<String> getSemanticErrors() {
        return semanticErrors;
    }

    public boolean hasErrors() {
        return !semanticErrors.isEmpty();
    }

    private void reportError(String message, Token token) {
        int line = (token != null) ? token.getLine() : 1;
        int col = (token != null) ? token.getColumn() : 1;
        semanticErrors.add("Semantic Error: " + message + " at line " + line + ", column " + col + ".");
    }

    private void reportError(String message, ParseTreeNode node) {
        Token t = findFirstToken(node);
        reportError(message, t);
    }

    private Token findFirstToken(ParseTreeNode node) {
        if (node == null) {
            return null;
        }
        if (node.getToken() != null) {
            return node.getToken();
        }
        for (ParseTreeNode child : node.getChildren()) {
            Token t = findFirstToken(child);
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private ParseTreeNode findChild(ParseTreeNode parent, String ruleName) {
        for (ParseTreeNode child : parent.getChildren()) {
            if (ruleName.equals(child.getRuleName())) {
                return child;
            }
        }
        return null;
    }

    private List<ParseTreeNode> findChildren(ParseTreeNode parent, String ruleName) {
        List<ParseTreeNode> result = new ArrayList<>();
        for (ParseTreeNode child : parent.getChildren()) {
            if (ruleName.equals(child.getRuleName())) {
                result.add(child);
            }
        }
        return result;
    }

    private boolean hasModifier(ParseTreeNode node, String modifierRule) {
        return findChild(node, modifierRule) != null;
    }

    private String extractTypeName(ParseTreeNode typeNode) {
        if (typeNode == null || typeNode.getChildren().isEmpty()) {
            return "error";
        }
        ParseTreeNode baseNode = typeNode.getChildren().get(0);
        if (baseNode.getToken() == null) {
            return "error";
        }
        String base = baseNode.getToken().getLexeme();
        boolean isArray = findChild(typeNode, "LSQU") != null;
        return isArray ? base + "[]" : base;
    }

    private String extractReturnTypeName(ParseTreeNode retTypeNode) {
        if (retTypeNode == null || retTypeNode.getChildren().isEmpty()) {
            return "error";
        }
        ParseTreeNode voidNode = findChild(retTypeNode, "VOID");
        if (voidNode != null) {
            return "void";
        }
        return extractTypeName(findChild(retTypeNode, "Type"));
    }

    private boolean isValidDataType(String type) {
        if (type == null || "error".equals(type) || "void".equals(type)) {
            return false;
        }
        String base = type.endsWith("[]") ? type.substring(0, type.length() - 2) : type;
        if ("int".equals(base) || "float".equals(base) || "boolean".equals(base) ||
            "char".equals(base) || "String".equals(base)) {
            return true;
        }
        return classScopes.containsKey(base);
    }

    private boolean isNumeric(String type) {
        return "int".equals(type) || "float".equals(type);
    }

    private boolean isAssignable(String targetType, String sourceType) {
        if ("error".equals(targetType) || "error".equals(sourceType)) {
            return true; // Suppress cascading errors
        }
        if (targetType == null || sourceType == null) {
            return false;
        }
        if (targetType.equals(sourceType)) {
            return true;
        }
        // Implicit widening: int -> float (float -> int is disallowed)
        return "float".equals(targetType) && "int".equals(sourceType);
    }

    public void analyze(ParseTreeNode programNode) {
        if (programNode == null) {
            return;
        }

        // Pass 1: Register classes, fields, method signatures, and parameters
        boolean hasValidMain = false;
        List<ParseTreeNode> classNodes = findChildren(programNode, "ClassDecl");
        for (ParseTreeNode classNode : classNodes) {
            if (registerClass(classNode)) {
                // Check if this class declared a valid main method
                String className = findChild(classNode, "IDENTIFIER").getToken().getLexeme();
                ScopedSymbolTable clsScope = classScopes.get(className);
                if (clsScope != null) {
                    SymbolEntry mainEntry = clsScope.resolveLocal("main");
                    if (mainEntry != null && "method".equals(mainEntry.getKind()) &&
                        mainEntry.isPublic() && mainEntry.isStatic() &&
                        "void".equals(mainEntry.getReturnType()) &&
                        (mainEntry.getParamTypes().isEmpty() ||
                         (mainEntry.getParamTypes().size() == 1 &&
                          "String[]".equals(mainEntry.getParamTypes().get(0))))) {
                        hasValidMain = true;
                    }
                }
            }
        }

        if (!hasValidMain) {
            Token anchor = findFirstToken(programNode);
            reportError("Missing 'public static void main' entry point method", anchor);
        }

        // Pass 2: Type-check field initializers and method bodies
        for (ParseTreeNode classNode : classNodes) {
            analyzeClassBody(classNode);
        }
    }

    private boolean registerClass(ParseTreeNode classNode) {
        ParseTreeNode idNode = findChild(classNode, "IDENTIFIER");
        if (idNode == null || idNode.getToken() == null) {
            return false;
        }
        Token classTok = idNode.getToken();
        String className = classTok.getLexeme();

        SymbolEntry classEntry = new SymbolEntry(
                className, "class", className, globalScope.getScopeName(),
                classTok.getLine(), classTok.getColumn(),
                hasModifier(classNode, "PUBLIC"), false
        );

        if (!globalScope.define(classEntry)) {
            reportError("Redeclaration of class '" + className + "'", classTok);
            classNode.setDataType("error");
            return false;
        }

        classNode.setDataType(className);
        classNode.setSymbolLink(classEntry);
        idNode.setDataType(className);
        idNode.setSymbolLink(classEntry);

        ScopedSymbolTable classScope = new ScopedSymbolTable("Class:" + className, "Class", globalScope);
        classScopes.put(className, classScope);

        ParseTreeNode memberList = findChild(classNode, "MemberList");
        if (memberList != null) {
            for (ParseTreeNode member : memberList.getChildren()) {
                if ("FieldDecl".equals(member.getRuleName())) {
                    registerField(member, classScope, className);
                } else if ("MethodDecl".equals(member.getRuleName())) {
                    registerMethod(member, classScope, className);
                }
            }
        }
        return true;
    }

    private void registerField(ParseTreeNode fieldNode, ScopedSymbolTable classScope, String className) {
        ParseTreeNode typeNode = findChild(fieldNode, "Type");
        ParseTreeNode idNode = findChild(fieldNode, "IDENTIFIER");
        if (idNode == null || idNode.getToken() == null) {
            return;
        }
        Token idTok = idNode.getToken();
        String fieldName = idTok.getLexeme();
        String fieldType = extractTypeName(typeNode);

        SymbolEntry fieldEntry = new SymbolEntry(
                fieldName, "field", fieldType, classScope.getScopeName(),
                idTok.getLine(), idTok.getColumn(),
                hasModifier(fieldNode, "PUBLIC"), hasModifier(fieldNode, "STATIC")
        );

        if (!classScope.define(fieldEntry)) {
            reportError("Redeclaration of field '" + fieldName + "' in class '" + className + "'", idTok);
            fieldNode.setDataType("error");
            return;
        }

        fieldNode.setDataType(fieldType);
        fieldNode.setSymbolLink(fieldEntry);
        idNode.setDataType(fieldType);
        idNode.setSymbolLink(fieldEntry);
    }

    private void registerMethod(ParseTreeNode methodNode, ScopedSymbolTable classScope, String className) {
        ParseTreeNode retTypeNode = findChild(methodNode, "ReturnType");
        ParseTreeNode nameNode = findChild(methodNode, "MethodName");
        ParseTreeNode paramListNode = findChild(methodNode, "ParamList");

        if (nameNode == null || nameNode.getToken() == null) {
            return;
        }
        Token nameTok = nameNode.getToken();
        String methodName = nameTok.getLexeme();
        String returnType = extractReturnTypeName(retTypeNode);
        boolean isPublic = hasModifier(methodNode, "PUBLIC");
        boolean isStatic = hasModifier(methodNode, "STATIC");

        List<String> paramTypes = new ArrayList<>();
        List<ParseTreeNode> paramNodes = (paramListNode != null)
                ? findChildren(paramListNode, "Param")
                : new ArrayList<>();
        for (ParseTreeNode paramNode : paramNodes) {
            paramTypes.add(extractTypeName(findChild(paramNode, "Type")));
        }

        SymbolEntry methodEntry = new SymbolEntry(
                methodName, "method", returnType, classScope.getScopeName(),
                nameTok.getLine(), nameTok.getColumn(),
                paramTypes, returnType, isPublic, isStatic
        );

        if (!classScope.define(methodEntry)) {
            reportError("Redeclaration of method '" + methodName + "' in class '" + className + "'", nameTok);
            methodNode.setDataType("error");
            return;
        }

        methodNode.setDataType(returnType);
        methodNode.setSymbolLink(methodEntry);
        nameNode.setDataType(returnType);
        nameNode.setSymbolLink(methodEntry);

        ScopedSymbolTable methodScope = new ScopedSymbolTable(
                "Method:" + className + "." + methodName, "Method", classScope);
        methodScopes.put(methodNode, methodScope);
        methodEntries.put(methodNode, methodEntry);

        for (ParseTreeNode paramNode : paramNodes) {
            ParseTreeNode pTypeNode = findChild(paramNode, "Type");
            ParseTreeNode pIdNode = findChild(paramNode, "IDENTIFIER");
            if (pIdNode == null || pIdNode.getToken() == null) {
                continue;
            }
            Token pTok = pIdNode.getToken();
            String pType = extractTypeName(pTypeNode);
            SymbolEntry paramEntry = new SymbolEntry(
                    pTok.getLexeme(), "parameter", pType, methodScope.getScopeName(),
                    pTok.getLine(), pTok.getColumn()
            );
            if (!methodScope.define(paramEntry)) {
                reportError("Redeclaration of parameter '" + pTok.getLexeme() +
                            "' in method '" + methodName + "'", pTok);
                paramNode.setDataType("error");
            } else {
                paramNode.setDataType(pType);
                paramNode.setSymbolLink(paramEntry);
                pIdNode.setDataType(pType);
                pIdNode.setSymbolLink(paramEntry);
            }
        }
    }

    private void analyzeClassBody(ParseTreeNode classNode) {
        ParseTreeNode idNode = findChild(classNode, "IDENTIFIER");
        if (idNode == null || idNode.getToken() == null) {
            return;
        }
        String className = idNode.getToken().getLexeme();
        ScopedSymbolTable clsScope = classScopes.get(className);
        if (clsScope == null) {
            return;
        }

        currentClassName = className;
        currentScope = clsScope;

        ParseTreeNode memberList = findChild(classNode, "MemberList");
        if (memberList == null) {
            return;
        }

        for (ParseTreeNode member : memberList.getChildren()) {
            if ("FieldDecl".equals(member.getRuleName())) {
                analyzeFieldInitializer(member);
            } else if ("MethodDecl".equals(member.getRuleName())) {
                analyzeMethodBody(member);
            }
        }
    }

    private void analyzeFieldInitializer(ParseTreeNode fieldNode) {
        ParseTreeNode typeNode = findChild(fieldNode, "Type");
        String fieldType = extractTypeName(typeNode);
        if (!isValidDataType(fieldType)) {
            reportError("Unknown or invalid field type '" + fieldType + "'", typeNode);
            fieldNode.setDataType("error");
        }

        ParseTreeNode exprNode = findChild(fieldNode, "Expression");
        if (exprNode != null) {
            String exprType = analyzeExpression(exprNode);
            if (isValidDataType(fieldType) && !isAssignable(fieldType, exprType)) {
                reportError("Incompatible type in field initialization: cannot assign '" +
                            exprType + "' to '" + fieldType + "'", exprNode);
            }
        }
    }

    private void analyzeMethodBody(ParseTreeNode methodNode) {
        ScopedSymbolTable mScope = methodScopes.get(methodNode);
        SymbolEntry mEntry = methodEntries.get(methodNode);
        if (mScope == null || mEntry == null) {
            return;
        }

        String retType = mEntry.getReturnType();
        if (!"void".equals(retType) && !isValidDataType(retType)) {
            reportError("Unknown return type '" + retType + "' for method '" + mEntry.getName() + "'", methodNode);
        }
        for (String pType : mEntry.getParamTypes()) {
            if (!isValidDataType(pType)) {
                reportError("Unknown parameter type '" + pType + "' in method '" + mEntry.getName() + "'", methodNode);
            }
        }

        ScopedSymbolTable previousScope = currentScope;
        SymbolEntry previousMethod = currentMethod;

        currentScope = mScope;
        currentMethod = mEntry;

        ParseTreeNode bodyBlock = findChild(methodNode, "Block");
        if (bodyBlock != null) {
            // Method top-level block shares the method scope (so params & locals share same-scope redeclaration checks)
            analyzeBlockInCurrentScope(bodyBlock);
            if (!"void".equals(retType) && !"error".equals(retType) && !guaranteesReturn(bodyBlock)) {
                reportError("Missing return statement in method '" + mEntry.getName() +
                            "' returning '" + retType + "'", methodNode);
            }
        }

        currentMethod = previousMethod;
        currentScope = previousScope;
    }

    private boolean guaranteesReturn(ParseTreeNode node) {
        if (node == null) {
            return false;
        }
        String rule = node.getRuleName();
        if ("ReturnStmt".equals(rule)) {
            return true;
        }
        if ("Block".equals(rule)) {
            return guaranteesReturn(findChild(node, "StmtList"));
        }
        if ("StmtList".equals(rule)) {
            for (ParseTreeNode stmt : node.getChildren()) {
                if (guaranteesReturn(stmt)) {
                    return true;
                }
            }
            return false;
        }
        if ("IfStmt".equals(rule)) {
            ParseTreeNode elseNode = findChild(node, "ELSE");
            if (elseNode == null) {
                return false;
            }
            List<ParseTreeNode> branches = new ArrayList<>();
            for (ParseTreeNode child : node.getChildren()) {
                String r = child.getRuleName();
                if (!"IF".equals(r) && !"LPAR".equals(r) && !"Expression".equals(r) &&
                    !"RPAR".equals(r) && !"ELSE".equals(r)) {
                    branches.add(child);
                }
            }
            return branches.size() == 2 && guaranteesReturn(branches.get(0)) && guaranteesReturn(branches.get(1));
        }
        return false;
    }

    private void analyzeBlockInNewScope(ParseTreeNode blockNode, String labelPrefix) {
        if (blockNode == null) {
            return;
        }
        Token tok = findFirstToken(blockNode);
        String scopeLabel = labelPrefix + "#" + (++blockCounter) +
                (tok != null ? "@L" + tok.getLine() : "");
        ScopedSymbolTable blockScope = new ScopedSymbolTable(scopeLabel, "Block", currentScope);
        ScopedSymbolTable prev = currentScope;
        currentScope = blockScope;
        analyzeBlockInCurrentScope(blockNode);
        currentScope = prev;
    }

    private void analyzeBlockInCurrentScope(ParseTreeNode blockNode) {
        ParseTreeNode stmtList = findChild(blockNode, "StmtList");
        if (stmtList == null) {
            return;
        }
        for (ParseTreeNode stmt : stmtList.getChildren()) {
            analyzeStatement(stmt);
        }
    }

    private void analyzeStatement(ParseTreeNode stmt) {
        if (stmt == null) {
            return;
        }
        switch (stmt.getRuleName()) {
            case "VarDecl":
                analyzeVarDecl(stmt);
                break;
            case "AssignStmt":
                analyzeAssignStmt(stmt);
                break;
            case "ExprStmt": {
                ParseTreeNode expr = findChild(stmt, "Expression");
                String type = analyzeExpression(expr);
                stmt.setDataType(type);
                break;
            }
            case "ReturnStmt":
                analyzeReturnStmt(stmt);
                break;
            case "IfStmt":
                analyzeIfStmt(stmt);
                break;
            case "WhileStmt":
                analyzeWhileStmt(stmt);
                break;
            case "ForStmt":
                analyzeForStmt(stmt);
                break;
            case "Block":
                analyzeBlockInNewScope(stmt, "Block");
                break;
            default:
                break;
        }
    }

    private void analyzeVarDecl(ParseTreeNode varDecl) {
        ParseTreeNode typeNode = findChild(varDecl, "Type");
        ParseTreeNode idNode = findChild(varDecl, "IDENTIFIER");
        String varType = extractTypeName(typeNode);

        if (!isValidDataType(varType)) {
            reportError("Unknown or invalid variable type '" + varType + "'", typeNode);
            varType = "error";
        }

        if (idNode != null && idNode.getToken() != null) {
            Token idTok = idNode.getToken();
            SymbolEntry entry = new SymbolEntry(
                    idTok.getLexeme(), "variable", varType, currentScope.getScopeName(),
                    idTok.getLine(), idTok.getColumn()
            );

            if (!currentScope.define(entry)) {
                reportError("Redeclaration of variable '" + idTok.getLexeme() +
                            "' in scope '" + currentScope.getScopeName() + "'", idTok);
                varDecl.setDataType("error");
            } else {
                varDecl.setDataType(varType);
                varDecl.setSymbolLink(entry);
                idNode.setDataType(varType);
                idNode.setSymbolLink(entry);
            }
        }

        ParseTreeNode initExpr = findChild(varDecl, "Expression");
        if (initExpr != null) {
            String initType = analyzeExpression(initExpr);
            if (!"error".equals(varType) && !isAssignable(varType, initType)) {
                reportError("Type mismatch in initialization: cannot assign '" +
                            initType + "' to '" + varType + "'", initExpr);
                varDecl.setDataType("error");
            }
        }
    }

    private void analyzeAssignStmt(ParseTreeNode assignStmt) {
        ParseTreeNode lvalNode = findChild(assignStmt, "LValue");
        ParseTreeNode rhsExpr = findChild(assignStmt, "Expression");

        String lhsType = analyzeLValue(lvalNode);
        String rhsType = analyzeExpression(rhsExpr);

        if (!isAssignable(lhsType, rhsType)) {
            reportError("Type mismatch in assignment: cannot assign '" +
                        rhsType + "' to '" + lhsType + "'", assignStmt);
            assignStmt.setDataType("error");
        } else {
            assignStmt.setDataType("error".equals(lhsType) || "error".equals(rhsType) ? "error" : lhsType);
        }
    }

    private String analyzeLValue(ParseTreeNode lvalNode) {
        if (lvalNode == null) {
            return "error";
        }
        ParseTreeNode idNode = findChild(lvalNode, "IDENTIFIER");
        if (idNode == null || idNode.getToken() == null) {
            return "error";
        }
        Token idTok = idNode.getToken();
        SymbolEntry entry = currentScope.resolve(idTok.getLexeme());
        if (entry == null) {
            reportError("Undeclared variable '" + idTok.getLexeme() + "'", idTok);
            idNode.setDataType("error");
            lvalNode.setDataType("error");
            return "error";
        }
        if ("class".equals(entry.getKind()) || "method".equals(entry.getKind())) {
            reportError("'" + idTok.getLexeme() + "' is a " + entry.getKind() + ", not an assignable variable", idTok);
            idNode.setDataType("error");
            lvalNode.setDataType("error");
            return "error";
        }

        idNode.setDataType(entry.getDataType());
        idNode.setSymbolLink(entry);

        String currentType = entry.getDataType();
        SymbolEntry lastSymbol = entry;

        for (ParseTreeNode child : lvalNode.getChildren()) {
            if ("ArrayAccess".equals(child.getRuleName())) {
                ParseTreeNode indexExpr = findChild(child, "Expression");
                String indexType = analyzeExpression(indexExpr);
                if (!"error".equals(indexType) && !"int".equals(indexType)) {
                    reportError("Array index must be of type 'int', found '" + indexType + "'", indexExpr);
                }
                if ("error".equals(currentType)) {
                    child.setDataType("error");
                } else if (!currentType.endsWith("[]")) {
                    reportError("Cannot index non-array type '" + currentType + "'", child);
                    currentType = "error";
                    child.setDataType("error");
                } else {
                    currentType = currentType.substring(0, currentType.length() - 2);
                    child.setDataType(currentType);
                }
            } else if ("MemberAccess".equals(child.getRuleName())) {
                ParseTreeNode memberId = findChild(child, "IDENTIFIER");
                if (memberId == null || memberId.getToken() == null) {
                    currentType = "error";
                    continue;
                }
                Token mTok = memberId.getToken();
                if ("error".equals(currentType)) {
                    child.setDataType("error");
                    continue;
                }
                ScopedSymbolTable targetClassScope = classScopes.get(currentType);
                if (targetClassScope == null) {
                    reportError("Cannot access field '" + mTok.getLexeme() + "' on non-class type '" + currentType + "'", mTok);
                    currentType = "error";
                    child.setDataType("error");
                    continue;
                }
                SymbolEntry fieldEntry = targetClassScope.resolveLocal(mTok.getLexeme());
                if (fieldEntry == null || !"field".equals(fieldEntry.getKind())) {
                    reportError("Undeclared field '" + mTok.getLexeme() + "' in class '" + currentType + "'", mTok);
                    currentType = "error";
                    child.setDataType("error");
                    continue;
                }
                currentType = fieldEntry.getDataType();
                lastSymbol = fieldEntry;
                memberId.setDataType(currentType);
                memberId.setSymbolLink(fieldEntry);
                child.setDataType(currentType);
                child.setSymbolLink(fieldEntry);
            }
        }

        lvalNode.setDataType(currentType);
        lvalNode.setSymbolLink(lastSymbol);
        return currentType;
    }

    private void analyzeReturnStmt(ParseTreeNode retStmt) {
        if (currentMethod == null) {
            return;
        }
        String expectedRet = currentMethod.getReturnType();
        ParseTreeNode expr = findChild(retStmt, "Expression");

        if ("void".equals(expectedRet)) {
            if (expr != null) {
                analyzeExpression(expr);
                reportError("Void method '" + currentMethod.getName() + "' cannot return a value", expr);
                retStmt.setDataType("error");
            } else {
                retStmt.setDataType("void");
            }
        } else {
            if (expr == null) {
                reportError("Method '" + currentMethod.getName() + "' must return a value of type '" + expectedRet + "'", retStmt);
                retStmt.setDataType("error");
            } else {
                String actualRet = analyzeExpression(expr);
                if (!isAssignable(expectedRet, actualRet)) {
                    reportError("Incompatible return type '" + actualRet + "' for method '" +
                                currentMethod.getName() + "' (expected '" + expectedRet + "')", expr);
                    retStmt.setDataType("error");
                } else {
                    retStmt.setDataType(actualRet);
                }
            }
        }
    }

    private void analyzeIfStmt(ParseTreeNode ifStmt) {
        ParseTreeNode condExpr = findChild(ifStmt, "Expression");
        String condType = analyzeExpression(condExpr);
        if (!"error".equals(condType) && !"boolean".equals(condType)) {
            reportError("Condition in 'if' statement must be of type 'boolean', found '" + condType + "'", condExpr);
        }

        for (ParseTreeNode child : ifStmt.getChildren()) {
            String r = child.getRuleName();
            if ("Block".equals(r)) {
                analyzeBlockInNewScope(child, "IfBlock");
            } else if (!"IF".equals(r) && !"LPAR".equals(r) && !"Expression".equals(r) &&
                       !"RPAR".equals(r) && !"ELSE".equals(r)) {
                analyzeStatement(child);
            }
        }
    }

    private void analyzeWhileStmt(ParseTreeNode whileStmt) {
        ParseTreeNode condExpr = findChild(whileStmt, "Expression");
        String condType = analyzeExpression(condExpr);
        if (!"error".equals(condType) && !"boolean".equals(condType)) {
            reportError("Condition in 'while' statement must be of type 'boolean', found '" + condType + "'", condExpr);
        }

        for (ParseTreeNode child : whileStmt.getChildren()) {
            String r = child.getRuleName();
            if ("Block".equals(r)) {
                analyzeBlockInNewScope(child, "WhileBlock");
            } else if (!"WHILE".equals(r) && !"LPAR".equals(r) && !"Expression".equals(r) && !"RPAR".equals(r)) {
                analyzeStatement(child);
            }
        }
    }

    private void analyzeForStmt(ParseTreeNode forStmt) {
        Token forTok = findFirstToken(forStmt);
        String loopScopeName = "ForScope#" + (++blockCounter) + (forTok != null ? "@L" + forTok.getLine() : "");
        ScopedSymbolTable forScope = new ScopedSymbolTable(loopScopeName, "Block", currentScope);
        ScopedSymbolTable prevScope = currentScope;
        currentScope = forScope;

        ParseTreeNode forInit = findChild(forStmt, "ForInit");
        if (forInit != null) {
            for (ParseTreeNode child : forInit.getChildren()) {
                if ("Expression".equals(child.getRuleName())) {
                    analyzeExpression(child);
                } else {
                    analyzeStatement(child);
                }
            }
        }

        ParseTreeNode forCond = findChild(forStmt, "ForCond");
        if (forCond != null) {
            ParseTreeNode condExpr = findChild(forCond, "Expression");
            if (condExpr != null) {
                String condType = analyzeExpression(condExpr);
                if (!"error".equals(condType) && !"boolean".equals(condType)) {
                    reportError("Condition in 'for' statement must be of type 'boolean', found '" + condType + "'", condExpr);
                }
            }
        }

        ParseTreeNode forUpdate = findChild(forStmt, "ForUpdate");
        if (forUpdate != null) {
            for (ParseTreeNode child : forUpdate.getChildren()) {
                if ("Expression".equals(child.getRuleName())) {
                    analyzeExpression(child);
                } else {
                    analyzeStatement(child);
                }
            }
        }

        for (ParseTreeNode child : forStmt.getChildren()) {
            String r = child.getRuleName();
            if ("Block".equals(r)) {
                analyzeBlockInCurrentScope(child);
            } else if (!"FOR".equals(r) && !"LPAR".equals(r) && !"ForInit".equals(r) &&
                       !"SEMICOLON".equals(r) && !"ForCond".equals(r) && !"ForUpdate".equals(r) &&
                       !"RPAR".equals(r)) {
                analyzeStatement(child);
            }
        }

        currentScope = prevScope;
    }

    private String analyzeExpression(ParseTreeNode exprNode) {
        if (exprNode == null) {
            return "error";
        }
        String rule = exprNode.getRuleName();

        if ("Expression".equals(rule)) {
            if (exprNode.getChildren().isEmpty()) {
                exprNode.setDataType("error");
                return "error";
            }
            ParseTreeNode inner = exprNode.getChildren().get(0);
            String t = analyzeExpression(inner);
            exprNode.setDataType(t);
            exprNode.setSymbolLink(inner.getSymbolLink());
            return t;
        }

        if ("ParenExpr".equals(rule)) {
            ParseTreeNode inner = findChild(exprNode, "Expression");
            String t = analyzeExpression(inner);
            exprNode.setDataType(t);
            if (inner != null) {
                exprNode.setSymbolLink(inner.getSymbolLink());
            }
            return t;
        }

        if ("LogicalExpr".equals(rule)) {
            ParseTreeNode left = exprNode.getChildren().get(0);
            ParseTreeNode opNode = exprNode.getChildren().get(1);
            ParseTreeNode right = exprNode.getChildren().get(2);
            String leftType = analyzeExpression(left);
            String rightType = analyzeExpression(right);
            String op = opNode.getToken().getLexeme();

            if ("error".equals(leftType) || "error".equals(rightType)) {
                exprNode.setDataType("error");
                return "error";
            }

            if ("==".equals(op) || "!=".equals(op)) {
                boolean compatible = leftType.equals(rightType) || (isNumeric(leftType) && isNumeric(rightType));
                if (!compatible) {
                    reportError("Operator '" + op + "' requires compatible operands, found '" +
                                leftType + "' and '" + rightType + "'", opNode.getToken());
                    exprNode.setDataType("error");
                    return "error";
                }
            } else {
                // Relational operators <, >, <=, >= require numeric operands
                if (!isNumeric(leftType) || !isNumeric(rightType)) {
                    reportError("Relational operator '" + op + "' requires numeric operands, found '" +
                                leftType + "' and '" + rightType + "'", opNode.getToken());
                    exprNode.setDataType("error");
                    return "error";
                }
            }
            exprNode.setDataType("boolean");
            return "boolean";
        }

        if ("AdditiveExpr".equals(rule) || "MultiplicativeExpr".equals(rule)) {
            ParseTreeNode left = exprNode.getChildren().get(0);
            ParseTreeNode opNode = exprNode.getChildren().get(1);
            ParseTreeNode right = exprNode.getChildren().get(2);
            String leftType = analyzeExpression(left);
            String rightType = analyzeExpression(right);
            String op = opNode.getToken().getLexeme();

            if ("error".equals(leftType) || "error".equals(rightType)) {
                exprNode.setDataType("error");
                return "error";
            }

            if (!isNumeric(leftType) || !isNumeric(rightType)) {
                reportError("Arithmetic operator '" + op + "' requires numeric operands, found '" +
                            leftType + "' and '" + rightType + "'", opNode.getToken());
                exprNode.setDataType("error");
                return "error";
            }

            String resultType = ("float".equals(leftType) || "float".equals(rightType)) ? "float" : "int";
            exprNode.setDataType(resultType);
            return resultType;
        }

        if ("UnaryExpr".equals(rule)) {
            ParseTreeNode opNode = exprNode.getChildren().get(0);
            ParseTreeNode operand = exprNode.getChildren().get(1);
            String op = opNode.getToken().getLexeme();
            String operandType = analyzeExpression(operand);

            if ("error".equals(operandType)) {
                exprNode.setDataType("error");
                return "error";
            }

            if ("!".equals(op)) {
                if (!"boolean".equals(operandType)) {
                    reportError("Unary operator '!' requires 'boolean' operand, found '" + operandType + "'",
                                opNode.getToken());
                    exprNode.setDataType("error");
                    return "error";
                }
                exprNode.setDataType("boolean");
                return "boolean";
            } else {
                // Unary '-'
                if (!isNumeric(operandType)) {
                    reportError("Unary operator '-' requires numeric operand, found '" + operandType + "'",
                                opNode.getToken());
                    exprNode.setDataType("error");
                    return "error";
                }
                exprNode.setDataType(operandType);
                return operandType;
            }
        }

        if ("PrimaryExpr".equals(rule)) {
            if (exprNode.getChildren().isEmpty()) {
                exprNode.setDataType("error");
                return "error";
            }
            ParseTreeNode leaf = exprNode.getChildren().get(0);
            Token tok = leaf.getToken();
            if (tok == null) {
                exprNode.setDataType("error");
                return "error";
            }
            switch (tok.getType()) {
                case NUMBER: {
                    String numType = tok.getLexeme().contains(".") ? "float" : "int";
                    leaf.setDataType(numType);
                    exprNode.setDataType(numType);
                    return numType;
                }
                case STRING: {
                    String strType = tok.getLexeme().startsWith("'") ? "char" : "String";
                    leaf.setDataType(strType);
                    exprNode.setDataType(strType);
                    return strType;
                }
                case BOOLEAN_LITERAL: {
                    leaf.setDataType("boolean");
                    exprNode.setDataType("boolean");
                    return "boolean";
                }
                case IDENTIFIER: {
                    SymbolEntry entry = currentScope.resolve(tok.getLexeme());
                    if (entry == null) {
                        reportError("Undeclared identifier '" + tok.getLexeme() + "'", tok);
                        leaf.setDataType("error");
                        exprNode.setDataType("error");
                        return "error";
                    }
                    leaf.setDataType(entry.getDataType());
                    leaf.setSymbolLink(entry);
                    exprNode.setDataType(entry.getDataType());
                    exprNode.setSymbolLink(entry);
                    return entry.getDataType();
                }
                default:
                    exprNode.setDataType("error");
                    return "error";
            }
        }

        if ("ArrayCreation".equals(rule)) {
            ParseTreeNode typeNode = findChild(exprNode, "Type");
            ParseTreeNode sizeExpr = findChild(exprNode, "Expression");
            String sizeType = analyzeExpression(sizeExpr);
            if (!"error".equals(sizeType) && !"int".equals(sizeType)) {
                reportError("Array size must be of type 'int', found '" + sizeType + "'", sizeExpr);
            }
            String elemType = (typeNode != null && typeNode.getToken() != null)
                    ? typeNode.getToken().getLexeme() : "error";
            if (!isValidDataType(elemType)) {
                reportError("Unknown array element type '" + elemType + "'", typeNode);
                exprNode.setDataType("error");
                return "error";
            }
            String arrayType = elemType + "[]";
            exprNode.setDataType(arrayType);
            return arrayType;
        }

        if ("ObjectCreation".equals(rule)) {
            ParseTreeNode idNode = findChild(exprNode, "IDENTIFIER");
            ParseTreeNode argList = findChild(exprNode, "ArgList");
            if (argList != null) {
                for (ParseTreeNode argExpr : findChildren(argList, "Expression")) {
                    analyzeExpression(argExpr);
                }
            }
            if (idNode == null || idNode.getToken() == null) {
                exprNode.setDataType("error");
                return "error";
            }
            Token clsTok = idNode.getToken();
            SymbolEntry clsEntry = globalScope.resolveLocal(clsTok.getLexeme());
            if (clsEntry == null || !"class".equals(clsEntry.getKind())) {
                reportError("Unknown class '" + clsTok.getLexeme() + "' in object creation", clsTok);
                idNode.setDataType("error");
                exprNode.setDataType("error");
                return "error";
            }
            idNode.setDataType(clsEntry.getDataType());
            idNode.setSymbolLink(clsEntry);
            exprNode.setDataType(clsEntry.getDataType());
            exprNode.setSymbolLink(clsEntry);
            return clsEntry.getDataType();
        }

        if ("ArrayAccess".equals(rule)) {
            ParseTreeNode targetExpr = exprNode.getChildren().get(0);
            ParseTreeNode indexExpr = findChild(exprNode, "Expression");
            String targetType = analyzeExpression(targetExpr);
            String indexType = analyzeExpression(indexExpr);

            if (!"error".equals(indexType) && !"int".equals(indexType)) {
                reportError("Array index must be of type 'int', found '" + indexType + "'", indexExpr);
            }
            if ("error".equals(targetType)) {
                exprNode.setDataType("error");
                return "error";
            }
            if (!targetType.endsWith("[]")) {
                reportError("Cannot apply array subscript '[]' to non-array type '" + targetType + "'", exprNode);
                exprNode.setDataType("error");
                return "error";
            }
            String elemType = targetType.substring(0, targetType.length() - 2);
            exprNode.setDataType(elemType);
            return elemType;
        }

        if ("MemberAccess".equals(rule)) {
            ParseTreeNode receiverExpr = exprNode.getChildren().get(0);
            ParseTreeNode memberId = findChild(exprNode, "IDENTIFIER");
            String receiverType = analyzeExpression(receiverExpr);

            if ("error".equals(receiverType) || memberId == null || memberId.getToken() == null) {
                exprNode.setDataType("error");
                return "error";
            }
            Token mTok = memberId.getToken();
            ScopedSymbolTable targetClassScope = classScopes.get(receiverType);
            if (targetClassScope == null) {
                reportError("Cannot access member '" + mTok.getLexeme() + "' on type '" + receiverType + "'", mTok);
                exprNode.setDataType("error");
                return "error";
            }
            SymbolEntry memberEntry = targetClassScope.resolveLocal(mTok.getLexeme());
            if (memberEntry == null || !"field".equals(memberEntry.getKind())) {
                reportError("Undeclared field '" + mTok.getLexeme() + "' in class '" + receiverType + "'", mTok);
                exprNode.setDataType("error");
                return "error";
            }
            memberId.setDataType(memberEntry.getDataType());
            memberId.setSymbolLink(memberEntry);
            exprNode.setDataType(memberEntry.getDataType());
            exprNode.setSymbolLink(memberEntry);
            return memberEntry.getDataType();
        }

        if ("MethodCall".equals(rule)) {
            return analyzeMethodCall(exprNode);
        }

        exprNode.setDataType("error");
        return "error";
    }

    private String analyzeMethodCall(ParseTreeNode callNode) {
        ParseTreeNode argList = findChild(callNode, "ArgList");
        List<ParseTreeNode> argExprs = (argList != null)
                ? findChildren(argList, "Expression")
                : new ArrayList<>();
        List<String> argTypes = new ArrayList<>();
        for (ParseTreeNode arg : argExprs) {
            argTypes.add(analyzeExpression(arg));
        }

        ParseTreeNode dotNode = findChild(callNode, "DOT");
        SymbolEntry methodEntry = null;
        Token callTok;

        if (dotNode != null) {
            // Receiver.method(args)
            ParseTreeNode receiverExpr = callNode.getChildren().get(0);
            ParseTreeNode methodNameNode = findChild(callNode, "MethodName");
            String receiverType = analyzeExpression(receiverExpr);

            if (methodNameNode == null || methodNameNode.getToken() == null) {
                callNode.setDataType("error");
                return "error";
            }
            callTok = methodNameNode.getToken();
            if ("error".equals(receiverType)) {
                callNode.setDataType("error");
                return "error";
            }
            ScopedSymbolTable targetClassScope = classScopes.get(receiverType);
            if (targetClassScope == null) {
                reportError("Cannot call method '" + callTok.getLexeme() +
                            "' on non-class type '" + receiverType + "'", callTok);
                callNode.setDataType("error");
                return "error";
            }
            methodEntry = targetClassScope.resolveLocal(callTok.getLexeme());
            if (methodEntry == null || !"method".equals(methodEntry.getKind())) {
                reportError("Undeclared method '" + callTok.getLexeme() +
                            "' in class '" + receiverType + "'", callTok);
                callNode.setDataType("error");
                return "error";
            }
            methodNameNode.setDataType(methodEntry.getReturnType());
            methodNameNode.setSymbolLink(methodEntry);
        } else {
            // Direct call: method(args)
            ParseTreeNode calleeNode = callNode.getChildren().get(0);
            if ("PrimaryExpr".equals(calleeNode.getRuleName()) && !calleeNode.getChildren().isEmpty()) {
                ParseTreeNode idLeaf = calleeNode.getChildren().get(0);
                callTok = idLeaf.getToken();
                if (callTok == null || callTok.getType() != TokenType.IDENTIFIER) {
                    reportError("Invalid method call target", calleeNode);
                    callNode.setDataType("error");
                    return "error";
                }
                methodEntry = currentScope.resolve(callTok.getLexeme());
                if (methodEntry == null || !"method".equals(methodEntry.getKind())) {
                    reportError("Undeclared method '" + callTok.getLexeme() + "'", callTok);
                    idLeaf.setDataType("error");
                    calleeNode.setDataType("error");
                    callNode.setDataType("error");
                    return "error";
                }
                idLeaf.setDataType(methodEntry.getReturnType());
                idLeaf.setSymbolLink(methodEntry);
                calleeNode.setDataType(methodEntry.getReturnType());
                calleeNode.setSymbolLink(methodEntry);
            } else {
                reportError("Invalid method call expression", calleeNode);
                callNode.setDataType("error");
                return "error";
            }
        }

        // Check argument count and types
        List<String> expectedParams = methodEntry.getParamTypes();
        if (argTypes.size() != expectedParams.size()) {
            reportError("Method '" + methodEntry.getName() + "' expects " + expectedParams.size() +
                        " argument(s), but got " + argTypes.size(), callTok);
        } else {
            for (int i = 0; i < expectedParams.size(); i++) {
                String expected = expectedParams.get(i);
                String actual = argTypes.get(i);
                if (!isAssignable(expected, actual)) {
                    reportError("Argument " + (i + 1) + " of method '" + methodEntry.getName() +
                                "' expects '" + expected + "', but found '" + actual + "'", argExprs.get(i));
                }
            }
        }

        String retType = methodEntry.getReturnType();
        callNode.setDataType(retType);
        callNode.setSymbolLink(methodEntry);
        return retType;
    }
}
