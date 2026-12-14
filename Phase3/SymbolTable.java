import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SymbolTable {
    public static class SymbolInfo {
        private final String name;
        private final List<String> occurrences;

        public SymbolInfo(String name) {
            this.name = name;
            this.occurrences = new ArrayList<>();
        }

        public void addOccurrence(int line, int col) {
            occurrences.add("line " + line + ", col " + col);
        }

        public String getName() { 
            return name; 
        }

        public List<String> getOccurrences() { 
            return occurrences; 
        }
    }

    private final Map<String, SymbolInfo> table = new LinkedHashMap<>();

    public void insert(String name, int line, int col) {
        table.putIfAbsent(name, new SymbolInfo(name));
        table.get(name).addOccurrence(line, col);
    }

    public void printTable() {
        System.out.println("\n--- Symbol Table (Identifiers) ---");
        System.out.printf("%-20s %-30s%n", "Identifier", "Positions");
        System.out.println("----------------------------------------------");
        for (SymbolInfo info : table.values()) {
            System.out.printf("%-20s %-30s%n", info.getName(), info.getOccurrences());
        }
    }
}