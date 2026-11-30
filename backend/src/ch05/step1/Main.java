package ch05.step1;

class Animal {
    private final String name;

    Animal(String name){
        if (name == null || name.isBlank()){
            throw new IllegalArgumentException("name");
        }
        this.name = name;
    }

    String getName() {
        return name;
    }
    String sound(){
        return "알 수 없는 소리";
    }
}
class Dog extends Animal {
    private final String breed;

    Dog(String name, String breed){
        super(name);
        this.breed = breed;
    }
}

public class Main {
    public static void main(String[] args){
        Dog dog = new Dog("초코","푸들");
        System.out.println(dog.getName());
        System.out.println(dog.getBreed());
        System.out.println(dog.sound());
    }
}
