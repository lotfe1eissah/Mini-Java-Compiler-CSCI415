import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class Main {
    public static void main(String[] args) {
        String filePath = "test_input.txt";
        if (args.length > 0) {
            filePath = args[0];
        }

        try {
            String source = new String(Files.readAllBytes(Paths.get(filePath)));
            SymbolTable symbolTable = new SymbolTable();
            Lexer lexer = new Lexer(source, symbolTable);

            List<Token> tokens = new ArrayList<>();
            Token token;
            while ((token = lexer.getNextToken()).getType() != TokenType.EOF) {
                tokens.add(token);
            }

            for (Token t : tokens) {
                System.out.println(t);
            }

            if (!lexer.getErrorMessages().isEmpty()) {
                System.out.println("\n--- Lexical Errors ---");
                for (String err : lexer.getErrorMessages()) {
                    System.err.println(err);
                }
            }

            symbolTable.printTable();

        } catch (IOException e) {
            System.err.println("Failed to read file: " + e.getMessage());
        }
    }
}