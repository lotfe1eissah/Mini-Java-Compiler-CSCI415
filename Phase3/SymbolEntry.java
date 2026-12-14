import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SymbolEntry {
    private final String name;
    private final String kind;      // class, field, method, parameter, variable
    private final String dataType;  // int, float, boolean, char, String, void, array/class types
    private final String scopeName;
    private final int line;
    private final int column;

    // Method-specific metadata
    private final List<String> paramTypes;
    private final String returnType;
    private final boolean isPublic;
    private final boolean isStatic;

    public SymbolEntry(String name, String kind, String dataType, String scopeName, int line, int column) {
        this(name, kind, dataType, scopeName, line, column, null, null, false, false);
    }

    public SymbolEntry(String name, String kind, String dataType, String scopeName,
                       int line, int column, boolean isPublic, boolean isStatic) {
        this(name, kind, dataType, scopeName, line, column, null, null, isPublic, isStatic);
    }

    public SymbolEntry(String name, String kind, String dataType, String scopeName,
                       int line, int column, List<String> paramTypes, String returnType,
                       boolean isPublic, boolean isStatic) {
        this.name = name;
        this.kind = kind;
        this.dataType = dataType;
        this.scopeName = scopeName;
        this.line = line;
        this.column = column;
        this.paramTypes = (paramTypes != null)
                ? Collections.unmodifiableList(new ArrayList<>(paramTypes))
                : Collections.emptyList();
        this.returnType = returnType;
        this.isPublic = isPublic;
        this.isStatic = isStatic;
    }

    public String getName() {
        return name;
    }

    public String getKind() {
        return kind;
    }

    public String getDataType() {
        return dataType;
    }

    public String getScopeName() {
        return scopeName;
    }

    public int getLine() {
        return line;
    }

    public int getColumn() {
        return column;
    }

    public List<String> getParamTypes() {
        return paramTypes;
    }

    public String getReturnType() {
        return returnType;
    }

    public boolean isPublic() {
        return isPublic;
    }

    public boolean isStatic() {
        return isStatic;
    }

    @Override
    public String toString() {
        if ("method".equals(kind)) {
            return name + " (method, returns " + returnType + ", params=" + paramTypes + ") @ " + scopeName;
        }
        return name + " (" + kind + ", " + dataType + ") @ " + scopeName;
    }
}
