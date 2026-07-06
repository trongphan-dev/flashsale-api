package Controller;

import Service.PrototypeBean;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
public class HelloController {
    @Autowired
    private ObjectProvider<PrototypeBean> provider;
    @GetMapping("/api/v1/hello")
    public boolean hello(@Valid String s) {
//        Map<String, String> characters = new HashMap<>();
//        characters.put("1", "()");
//        characters.put("2", "{}");
//        characters.put("3", "[]");
        int stringLength = s.length();
        boolean isCorrectString = true;
        if (stringLength < 1 || stringLength % 2 != 0) {
            return false;
        }

//        String value1 = characters.get("1");
//        String value2 = characters.get("2");
//        String value3 = characters.get("3");
//        String twoCharacters = s.charAt(0) + String.valueOf(s.charAt(1));
//
//        if (stringLength <= 2 &&  twoCharacters.equals(value1)) {
//            isCorrectString = true;
//        }
        String value1 = "";
        String value2 = "";
        for (int i = 0; i < stringLength; i++) {
            value1 = String.valueOf(s.charAt(i));
            if (stringLength - i <= 0 ) {
                break;
            }
            value2 = String.valueOf(s.charAt(stringLength - 1 - i));
            if (!value1.equals(value2)) {
                return false;
            }
        }
        return isCorrectString;
    }
}
