import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ScopedSymbolTable {
    private final String scopeName;
    private final String scopeKind; // Global, Class, Method, Block
    private final ScopedSymbolTable parentScope;
    private final List<ScopedSymbolTable> childScopes = new ArrayList<>();
    private final Map<String, SymbolEntry> entries = new LinkedHashMap<>();

    public ScopedSymbolTable(String scopeName, String scopeKind, ScopedSymbolTable parentScope) {
        this.scopeName = scopeName;
        this.scopeKind = scopeKind;
        this.parentScope = parentScope;
        if (parentScope != null) {
            parentScope.childScopes.add(this);
        }
    }

    public String getScopeName() {
        return scopeName;
    }

    public String getScopeKind() {
        return scopeKind;
    }

    public ScopedSymbolTable getParentScope() {
        return parentScope;
    }

    public List<ScopedSymbolTable> getChildScopes() {
        return childScopes;
    }

    public Map<String, SymbolEntry> getEntries() {
        return entries;
    }

    /**
     * Defines a symbol in the current scope.
     * Detects redeclarations in the same scope (while allowing local variables/parameters
     * in nested Method/Block scopes to shadow class fields in enclosing Class scopes).
     */
    public boolean define(SymbolEntry entry) {
        if (entries.containsKey(entry.getName())) {
            return false;
        }
        entries.put(entry.getName(), entry);
        return true;
    }

    /**
     * Looks up a symbol only in the current scope.
     */
    public SymbolEntry resolveLocal(String name) {
        return entries.get(name);
    }

    /**
     * Resolves a symbol by searching the current scope and walking up through parent scopes.
     */
    public SymbolEntry resolve(String name) {
        SymbolEntry found = entries.get(name);
        if (found != null) {
            return found;
        }
        if (parentScope != null) {
            return parentScope.resolve(name);
        }
        return null;
    }

    public void printAllScopes() {
        System.out.println("\n=== Scoped Symbol Table Dump ===");
        printScopeRecursive(0);
    }

    private void printScopeRecursive(int depth) {
        String indent = "  ".repeat(depth);
        System.out.println(indent + "Scope [" + scopeKind + "] : " + scopeName);
        if (entries.isEmpty()) {
            System.out.println(indent + "  (empty)");
        } else {
            System.out.printf("%s  %-16s %-11s %-14s %-10s %s%n",
                    indent, "Name", "Kind", "Type", "Pos", "Details");
            System.out.println(indent + "  --------------------------------------------------------------------");
            for (SymbolEntry e : entries.values()) {
                String pos = e.getLine() + ":" + e.getColumn();
                String details = "";
                if ("method".equals(e.getKind())) {
                    String mods = (e.isPublic() ? "public " : "") + (e.isStatic() ? "static " : "");
                    details = mods + "params=" + e.getParamTypes() + ", return=" + e.getReturnType();
                } else if ("field".equals(e.getKind())) {
                    String mods = (e.isPublic() ? "public " : "") + (e.isStatic() ? "static" : "");
                    details = mods.trim();
                }
                System.out.printf("%s  %-16s %-11s %-14s %-10s %s%n",
                        indent, e.getName(), e.getKind(), e.getDataType(), pos, details);
            }
        }
        for (ScopedSymbolTable child : childScopes) {
            child.printScopeRecursive(depth + 1);
        }
    }
}
