import java.util.ArrayList;
import java.util.List;

public class ParseTreeNode {
    private final String ruleName;
    private final Token token;
    private final List<ParseTreeNode> children;

    // Optional fields used in Phase 3 (Semantic Analysis)
    private String dataType;
    private Object symbolLink;

    public ParseTreeNode(String ruleName) {
        this(ruleName, null);
    }

    public ParseTreeNode(String ruleName, Token token) {
        this.ruleName = ruleName;
        this.token = token;
        this.children = new ArrayList<>();
    }

    public void addChild(ParseTreeNode child) {
        if (child != null) {
            children.add(child);
        }
    }

    public String getRuleName() {
        return ruleName;
    }

    public Token getToken() {
        return token;
    }

    public List<ParseTreeNode> getChildren() {
        return children;
    }

    public String getDataType() {
        return dataType;
    }

    public void setDataType(String dataType) {
        this.dataType = dataType;
    }

    public Object getSymbolLink() {
        return symbolLink;
    }

    public void setSymbolLink(Object symbolLink) {
        this.symbolLink = symbolLink;
    }

    public void printTree(String indent) {
        StringBuilder sb = new StringBuilder();
        sb.append(indent).append(ruleName);
        if (token != null) {
            sb.append(" [").append(token.getType())
              .append(": '").append(token.getLexeme()).append("'")
              .append(" @ ").append(token.getLine()).append(":").append(token.getColumn())
              .append("]");
        }
        System.out.println(sb.toString());
        for (ParseTreeNode child : children) {
            child.printTree(indent + "  ");
        }
    }
}
