public class AnnotatedTreePrinter {
    public static void print(ParseTreeNode root) {
        System.out.println("\n=== Annotated Parse Tree ===");
        printNode(root, "");
    }

    private static void printNode(ParseTreeNode node, String indent) {
        if (node == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(indent).append(node.getRuleName());

        Token t = node.getToken();
        if (t != null) {
            sb.append(" [").append(t.getType())
              .append(": '").append(t.getLexeme()).append("'")
              .append(" @ ").append(t.getLine()).append(":").append(t.getColumn())
              .append("]");
        }

        if (node.getDataType() != null || node.getSymbolLink() != null) {
            sb.append(" {");
            boolean needSep = false;
            if (node.getDataType() != null) {
                sb.append("type: ").append(node.getDataType());
                needSep = true;
            }
            if (node.getSymbolLink() instanceof SymbolEntry) {
                SymbolEntry entry = (SymbolEntry) node.getSymbolLink();
                if (needSep) {
                    sb.append(" | ");
                }
                sb.append("symbol: ").append(entry.toString());
            }
            sb.append("}");
        }

        System.out.println(sb.toString());
        for (ParseTreeNode child : node.getChildren()) {
            printNode(child, indent + "  ");
        }
    }
}
